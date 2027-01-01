package org.fogofwarlabs.sc4j.net.nat.mapping;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.TaskGroup;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * Maps a UDP port with UPnP Internet Gateway Device versions 1 and 2 at one device: an SSDP search finds the devices
 * ({@link #search(PortMappingConfiguration, WorkLane)}), a device's description names the control URL of its WAN connection service
 * ({@code WANIPConnection} version 2 first, then version 1, then {@code WANPPPConnection}), and SOAP actions read the external address
 * ({@code GetExternalIPAddress}), map ({@code AddPortMapping}, {@code AddAnyPortMapping} on version 2), renew (the same
 * {@code AddPortMapping}) and delete ({@code DeletePortMapping}). The mapping's internal client is the local address facing the device. A
 * conflict (error {@value #ERROR_CONFLICT}) is answered with another external port, or on version 2 with {@code AddAnyPortMapping}; a device
 * that takes only permanent leases (error {@value #ERROR_ONLY_PERMANENT_LEASES}) is asked again with lease {@code 0}.
 * <p>
 * Before mapping, the client removes leftover mappings of this computer: the device's mappings ({@code GetGenericPortMappingEntry}) of the
 * UDP protocol to the local address with the configured description whose internal port no socket of this computer holds.
 * <p>
 * The device is trusted only at the address that answered the search: its description and control URLs must name that address. Its HTTP
 * requests go out from the local address its search went out from.
 */
final class UpnpClient implements MappingClient {
    private static final @NotNull Logger LOGGER = Logger.of(UpnpClient.class);
    private static final @NotNull String SEARCH_LABEL = "upnp-search";
    private static final @NotNull List<@NotNull String> SEARCH_TARGETS = List.of("urn:schemas-upnp-org:device:InternetGatewayDevice:1",
                                                                                 "urn:schemas-upnp-org:device:InternetGatewayDevice:2");
    private static final @NotNull String SEARCH_OK_PREFIX = "HTTP/1.1 200";
    private static final @NotNull String LOCATION_HEADER = "location:";
    private static final int SEARCH_WAIT_SECONDS = 1;
    private static final int SEARCH_SENDS = 2;
    private static final int MAXIMUM_SEARCH_ANSWER_LENGTH = 2048;

    private static final @NotNull List<@NotNull String> SERVICE_TYPES = List.of("urn:schemas-upnp-org:service:WANIPConnection:2",
                                                                                "urn:schemas-upnp-org:service:WANIPConnection:1",
                                                                                "urn:schemas-upnp-org:service:WANPPPConnection:1");
    private static final @NotNull String VERSION_2_SERVICE_TYPE = "urn:schemas-upnp-org:service:WANIPConnection:2";
    private static final @NotNull String HTTP_SCHEME = "http";
    private static final int HTTP_OK = 200;
    /**
     * The time an HTTP connection or request to the device may take, in milliseconds.
     */
    private static final long HTTP_TIMEOUT_MILLIS = 8_000L;
    private static final int MAXIMUM_DOCUMENT_LENGTH = 65_536;

    private static final @NotNull String UDP_PROTOCOL = "UDP";
    private static final @NotNull String ANY_REMOTE_HOST = "";
    private static final @NotNull String ENABLED = "1";
    private static final @NotNull String NO_ADDRESS = "0.0.0.0";
    private static final int PERMANENT_LEASE = 0;
    private static final int DYNAMIC_PORT_MINIMUM = 49_152;
    private static final int DYNAMIC_PORT_COUNT = 16_384;
    private static final int MAXIMUM_ADD_ATTEMPTS = 4;
    private static final int MAXIMUM_LISTED_MAPPINGS = 256;
    private static final int MAXIMUM_NUMBER_DIGITS = 9;
    /**
     * The SOAP error of a mapping whose external port another client holds.
     */
    private static final int ERROR_CONFLICT = 718;
    /**
     * The SOAP error of a device that takes only mappings with lease {@code 0}.
     */
    private static final int ERROR_ONLY_PERMANENT_LEASES = 725;

    /**
     * Holds the answer to a SOAP action: the HTTP status, the UPnP error code of a fault and the parsed document.
     */
    private static final class SoapAnswer {
        private final int status;
        private final int errorCode;
        private final @Nullable Document document;

        private SoapAnswer(int status, int errorCode, @Nullable Document document) {
            this.status    = status;
            this.errorCode = errorCode;
            this.document  = document;
        }

        private boolean isSuccess() {
            return this.status == HTTP_OK && this.document != null;
        }

        private @Nullable String readValue(@NotNull String name) {
            return this.document == null ? null : readText(this.document.getDocumentElement(), name);
        }

        private @NotNull String describe() {
            return this.errorCode > 0 ? "error " + this.errorCode : "HTTP " + this.status;
        }
    }

    /**
     * Searches UPnP devices with SSDP. A search to a multicast address goes out from each IPv4 address of the local interfaces that are up,
     * not loopback and support multicast, on a socket bound to that address; a search to another address, or with no such interface, goes out
     * from one socket. Each search waits the configured answer time and takes every device that answers with a location at its own address.
     *
     * @param configuration the search address and the answer time
     * @param lane          the lane of the searches and of the clients' HTTP requests, such as a blocking lane
     * @return a client for each device found, not yet checked with {@link #find()}
     */
    static @NotNull List<@NotNull UpnpClient> search(@NotNull PortMappingConfiguration configuration, @NotNull WorkLane lane) {
        List<Callable<List<UpnpClient>>> searches = new ArrayList<>();
        List<UpnpClient> devices = new ArrayList<>();

        if (configuration.getSearchAddress().getAddress().isMulticastAddress()) {
            try {
                for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!networkInterface.isUp() || networkInterface.isLoopback() || !networkInterface.supportsMulticast()) {
                        continue;
                    }

                    for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                        if (address instanceof Inet4Address) {
                            searches.add(() -> searchFrom(configuration, address, networkInterface, lane));
                        }
                    }
                }
            } catch (SocketException exception) {
                LOGGER.debug("BEACON.LINK: the interfaces for the SSDP search are not available: {0}", exception.getMessage());
            }
        }

        if (searches.isEmpty()) {
            searches.add(() -> searchFrom(configuration, null, null, lane));
        }

        try (TaskGroup group = lane.openGroup(SEARCH_LABEL)) {
            List<Future<List<UpnpClient>>> found = new ArrayList<>();

            for (Callable<List<UpnpClient>> search : searches) {
                found.add(group.fork(search));
            }

            for (Future<List<UpnpClient>> answer : found) {
                devices.addAll(answer.get());
            }
        } catch (ExecutionException exception) {
            LOGGER.debug("BEACON.LINK: the SSDP search failed: {0}", exception.getCause().toString());
        } catch (CancellationException exception) {
            LOGGER.debug("BEACON.LINK: the SSDP search was cancelled");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        return devices;
    }

    /**
     * Searches UPnP devices from one socket: the search for each device type, sent twice in the answer time, and every answer with a
     * location at the answering address.
     *
     * @param configuration    the search address and the answer time
     * @param localAddress     the local address the socket is bound to, or {@code null} for any
     * @param networkInterface the interface multicast searches go out on, or {@code null} for the system's choice
     * @param lane             the lane of the found clients' HTTP requests
     * @return a client for each device found
     */
    private static @NotNull List<@NotNull UpnpClient> searchFrom(@NotNull PortMappingConfiguration configuration,
                                                                 @Nullable InetAddress localAddress, @Nullable NetworkInterface networkInterface,
                                                                 @NotNull WorkLane lane) {
        List<UpnpClient> devices = new ArrayList<>();

        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(localAddress, 0))) {
            long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(configuration.getAnswerMillis());
            long resendNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(configuration.getAnswerMillis() / SEARCH_SENDS);
            Set<String> locations = new HashSet<>();
            byte[] buffer = new byte[MAXIMUM_SEARCH_ANSWER_LENGTH];
            int sends = 1;

            if (networkInterface != null) {
                socket.setOption(StandardSocketOptions.IP_MULTICAST_IF, networkInterface);
            }

            sendSearch(socket, configuration.getSearchAddress());

            while (true) {
                long nowNanos = System.nanoTime();

                if (nowNanos >= deadlineNanos) {
                    return devices;
                }

                if (sends < SEARCH_SENDS && nowNanos >= resendNanos) {
                    sendSearch(socket, configuration.getSearchAddress());
                    sends++;
                }

                long untilNanos = sends < SEARCH_SENDS ? Math.min(resendNanos, deadlineNanos) : deadlineNanos;
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);

                socket.setSoTimeout((int) Math.max(1L, TimeUnit.NANOSECONDS.toMillis(untilNanos - nowNanos)));

                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException | PortUnreachableException exception) {
                    // No answer yet, or an earlier datagram reached a closed port: wait for the next one.
                    continue;
                }

                String location = readLocation(packet);
                URI uri = location == null || !locations.add(location) ? null : parseLocation(location);

                if (uri != null && isAt(uri, packet.getAddress())) {
                    GatewayRoute device = new GatewayRoute(localAddress, new InetSocketAddress(packet.getAddress(), Math.max(uri.getPort(), 0)));

                    devices.add(new UpnpClient(configuration, device, uri, lane));
                }
            }
        } catch (IOException exception) {
            LOGGER.debug("BEACON.LINK: no SSDP search from {0}: {1}", localAddress, exception.getMessage());

            return devices;
        }
    }

    /**
     * Sends the search for each device type.
     *
     * @param socket the socket to send from
     * @param target the search address and port
     * @throws IOException if a datagram cannot be sent
     */
    private static void sendSearch(@NotNull DatagramSocket socket, @NotNull InetSocketAddress target) throws IOException {
        for (String searchTarget : SEARCH_TARGETS) {
            byte[] request = ("M-SEARCH * HTTP/1.1\r\n" +
                              "HOST: " + target.getAddress().getHostAddress() + ":" + target.getPort() + "\r\n" +
                              "MAN: \"ssdp:discover\"\r\n" +
                              "MX: " + SEARCH_WAIT_SECONDS + "\r\n" +
                              "ST: " + searchTarget + "\r\n" +
                              "\r\n").getBytes(StandardCharsets.ISO_8859_1);

            socket.send(new DatagramPacket(request, request.length, target));
        }
    }

    private static @Nullable URI parseLocation(@NotNull String location) {
        try {
            return new URI(location);
        } catch (URISyntaxException exception) {
            return null;
        }
    }

    private static @NotNull DocumentBuilder createDocumentBuilder() throws IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();

        try {
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            return factory.newDocumentBuilder();
        } catch (ParserConfigurationException exception) {
            throw Exceptions.newIOException(exception, "The XML parser cannot be configured: {0}", exception.getMessage());
        }
    }

    private static @NotNull Document parseDocument(byte @NotNull [] contents) throws IOException {
        try {
            return createDocumentBuilder().parse(new ByteArrayInputStream(contents));
        } catch (SAXException exception) {
            throw Exceptions.newIOException(exception, "Invalid XML: {0}", exception.getMessage());
        }
    }

    /**
     * Reads the trimmed text of the first element of a local name below an element.
     *
     * @param parent the element to search below
     * @param name   the local name
     * @return the trimmed text, or {@code null} if no element has the name
     */
    private static @Nullable String readText(@NotNull Element parent, @NotNull String name) {
        NodeList elements = parent.getElementsByTagNameNS("*", name);

        return elements.getLength() == 0 ? null : elements.item(0).getTextContent().strip();
    }

    /**
     * Reads a response body of at most {@value #MAXIMUM_DOCUMENT_LENGTH} bytes.
     *
     * @param response the response
     * @return the body
     * @throws IOException if the body cannot be read or is longer than the limit
     */
    private static byte @NotNull [] readBody(@NotNull HttpResponse<InputStream> response) throws IOException {
        try (InputStream input = response.body()) {
            byte[] contents = input.readNBytes(MAXIMUM_DOCUMENT_LENGTH + 1);

            if (contents.length > MAXIMUM_DOCUMENT_LENGTH) {
                throw Exceptions.newIOException("The answer is longer than {0} bytes.", MAXIMUM_DOCUMENT_LENGTH);
            }

            return contents;
        }
    }

    /**
     * Reads a decimal number of an answer.
     *
     * @param text the text of the answer, or {@code null} if the answer has none
     * @return the number, or {@code -1} if the text is missing or no decimal number of at most nine digits
     */
    private static int parseNumber(@Nullable String text) {
        if (text == null || text.isEmpty() || text.length() > MAXIMUM_NUMBER_DIGITS || !text.chars().allMatch(Character::isDigit)) {
            return -1;
        }

        return Integer.parseInt(text);
    }

    private static @NotNull String escapeXml(@NotNull String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /**
     * Reads the location of an SSDP search answer.
     *
     * @param packet the received datagram
     * @return the location, or {@code null} if the datagram is no positive search answer with a location
     */
    private static @Nullable String readLocation(@NotNull DatagramPacket packet) {
        String text = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.ISO_8859_1);
        String[] lines = text.split("\r?\n");

        if (lines.length == 0 || !lines[0].startsWith(SEARCH_OK_PREFIX)) {
            return null;
        }

        for (String line : lines) {
            if (line.toLowerCase(Locale.ROOT).startsWith(LOCATION_HEADER)) {
                return line.substring(LOCATION_HEADER.length()).strip();
            }
        }

        return null;
    }

    /**
     * Tells whether a URL is a plain HTTP URL at an address.
     *
     * @param uri     the URL
     * @param address the address
     * @return {@code true} if the URL is an HTTP URL whose host is the address, {@code false} otherwise
     */
    private static boolean isAt(@NotNull URI uri, @NotNull InetAddress address) {
        String host = uri.getHost();

        if (!HTTP_SCHEME.equalsIgnoreCase(uri.getScheme()) || host == null) {
            return false;
        }

        try {
            return InetAddress.ofLiteral(host).equals(address);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    /**
     * Tells whether no socket of this computer holds a UDP port.
     *
     * @param port the UDP port
     * @return {@code true} if a socket on every local address can take the port, {@code false} otherwise
     */
    private static boolean isPortFree(int port) {
        try (DatagramSocket socket = new DatagramSocket(port)) {
            return socket.getLocalPort() == port;
        } catch (SocketException exception) {
            return false;
        }
    }


    private final @NotNull PortMappingConfiguration configuration;

    private final @NotNull GatewayRoute gateway;
    private final @NotNull URI location;

    private final @NotNull HttpClient http;
    private final @NotNull Random random;

    private @Nullable URI controlUrl;
    private @Nullable String serviceType;
    private @Nullable InetAddress localAddress;

    private @Nullable InetAddress externalAddress;
    private @NotNull String problem;

    /**
     * Creates a {@link UpnpClient} instance.
     *
     * @param configuration the times and the description
     * @param gateway       the device's address, the port of its description and the local address its search went out from
     * @param location      the URL of the device's description
     * @param lane          the lane of the HTTP client's tasks
     */
    private UpnpClient(@NotNull PortMappingConfiguration configuration, @NotNull GatewayRoute gateway, @NotNull URI location, @NotNull WorkLane lane) {
        HttpClient.Builder http = HttpClient.newBuilder()
                                            .executor(lane)
                                            .version(HttpClient.Version.HTTP_1_1)
                                            .connectTimeout(Duration.ofMillis(HTTP_TIMEOUT_MILLIS))
                                            .followRedirects(HttpClient.Redirect.NEVER)
                                            .proxy(HttpClient.Builder.NO_PROXY);
        InetAddress searchAddress = gateway.findLocalAddress();

        if (searchAddress != null) {
            http.localAddress(searchAddress);
        }

        this.configuration = configuration;

        this.gateway  = gateway;
        this.location = location;

        this.http   = http.build();
        this.random = new SecureRandom();

        this.controlUrl   = null;
        this.serviceType  = null;
        this.localAddress = null;

        this.externalAddress = null;
        this.problem         = "no WAN service";
    }

    /**
     * @return the protocol of this client
     */
    @Override
    public @NotNull MappingProtocol getProtocol() {
        return MappingProtocol.UPNP;
    }

    /**
     * @return the device this client asks and the local address its requests go out from
     */
    @Override
    public @NotNull GatewayRoute getGateway() {
        return this.gateway;
    }

    /**
     * @return why the protocol gave no mapping, such as {@code no WAN service}
     */
    @Override
    public @NotNull String getProblem() {
        return this.problem;
    }

    /**
     * @return the external address the device reported to {@link #find()}, or {@code null} before a device answered
     */
    @Override
    public @Nullable InetAddress findExternalAddress() {
        return this.externalAddress;
    }

    /**
     * Reads the device's description and external address and removes the leftover mappings of this computer.
     *
     * @return {@code true} if the device has a WAN connection service with an external address, {@code false} otherwise
     */
    @Override
    public boolean find() {
        try {
            if (!this.useDevice()) {
                return false;
            }

            this.removeLeftovers();

            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            this.problem = "interrupted";

            return false;
        }
    }

    /**
     * Reads the device's description and chooses its WAN connection service with an external address.
     *
     * @return {@code true} if the device has one, {@code false} otherwise
     * @throws InterruptedException if the thread is interrupted while it waits for the device
     */
    private boolean useDevice() throws InterruptedException {
        URI description = this.location;
        Document document;

        try {
            HttpResponse<InputStream> response = this.http.send(HttpRequest.newBuilder(description)
                                                                           .timeout(Duration.ofMillis(HTTP_TIMEOUT_MILLIS))
                                                                           .GET()
                                                                           .build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] contents = readBody(response);

            if (response.statusCode() != HTTP_OK) {
                this.problem = "HTTP " + response.statusCode();

                return false;
            }

            document = parseDocument(contents);
        } catch (IOException | IllegalArgumentException exception) {
            this.problem = "no description: " + exception.getMessage();

            return false;
        }

        String base = readText(document.getDocumentElement(), "URLBase");
        URI baseUri = base == null || base.isEmpty() ? description : URI.create(base);
        NodeList services = document.getElementsByTagNameNS("*", "service");

        this.problem = "no WAN service";

        for (String type : SERVICE_TYPES) {
            for (int index = 0; index < services.getLength(); index++) {
                Node service = services.item(index);
                String serviceType = service instanceof Element element ? readText(element, "serviceType") : null;
                String control = serviceType != null && serviceType.equals(type) ? readText((Element) service, "controlURL") : null;

                if (control != null && this.useService(baseUri, control, type)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Takes a WAN connection service whose control URL is at the device's address and that reports an external IPv4 address.
     *
     * @param base    the base URL of the description
     * @param control the service's control URL, relative to the base
     * @param type    the service type
     * @return {@code true} if the service is taken, {@code false} otherwise
     * @throws InterruptedException if the thread is interrupted while it waits for the device
     */
    private boolean useService(@NotNull URI base, @NotNull String control, @NotNull String type) throws InterruptedException {
        URI resolved;

        try {
            resolved = base.resolve(control);
        } catch (IllegalArgumentException exception) {
            return false;
        }

        if (!isAt(resolved, this.gateway.getAddress().getAddress())) {
            return false;
        }

        InetAddress local = GatewayDatagramUtils.findLocalAddress(this.gateway);

        if (!(local instanceof Inet4Address)) {
            return false;
        }

        this.controlUrl   = resolved;
        this.serviceType  = type;
        this.localAddress = local;

        SoapAnswer answer = this.call("GetExternalIPAddress");
        String external = answer.readValue("NewExternalIPAddress");

        if (!answer.isSuccess() || external == null || external.isEmpty() || external.equals(NO_ADDRESS)) {
            this.problem = answer.isSuccess() ? "no external address" : answer.describe();

            return false;
        }

        try {
            this.externalAddress = InetAddress.ofLiteral(external);
        } catch (IllegalArgumentException exception) {
            this.problem = "invalid external address";

            return false;
        }

        return this.externalAddress instanceof Inet4Address;
    }

    /**
     * Removes the device's leftover mappings of this computer: UDP, to the local address, with the configured description, and with an
     * internal port no socket of this computer holds.
     *
     * @throws InterruptedException if the thread is interrupted while it waits for the device
     */
    private void removeLeftovers() throws InterruptedException {
        InetAddress local = this.localAddress;
        List<Integer> leftovers = new ArrayList<>();

        if (local == null) {
            return;
        }

        for (int index = 0; index < MAXIMUM_LISTED_MAPPINGS; index++) {
            SoapAnswer entry = this.call("GetGenericPortMappingEntry", "NewPortMappingIndex", Integer.toString(index));

            if (!entry.isSuccess()) {
                break;
            }

            int externalPort = parseNumber(entry.readValue("NewExternalPort"));
            int internalPort = parseNumber(entry.readValue("NewInternalPort"));

            if (UDP_PROTOCOL.equalsIgnoreCase(entry.readValue("NewProtocol")) &&
                local.getHostAddress().equals(entry.readValue("NewInternalClient")) &&
                this.configuration.getDescription().equals(entry.readValue("NewPortMappingDescription")) &&
                externalPort > 0 && internalPort > 0 && isPortFree(internalPort)) {
                leftovers.add(externalPort);
            }
        }

        for (int externalPort : leftovers) {
            SoapAnswer answer = this.call("DeletePortMapping", "NewRemoteHost", ANY_REMOTE_HOST,
                                          "NewExternalPort", Integer.toString(externalPort),
                                          "NewProtocol", UDP_PROTOCOL);

            LOGGER.info("BEACON.LINK: port mapping leftover :{0}/UDP {1}", externalPort, answer.isSuccess() ? "removed" : answer.describe());
        }
    }

    /**
     * Asks the device found by {@link #find()} to map a local UDP port at the same external port; a conflict moves to another external port
     * (on version 2 the device chooses it), a device that takes only permanent leases is asked with lease {@code 0}.
     *
     * @param internalPort the local UDP port
     * @param leaseSeconds the lease to ask for
     * @return the granted mapping, or {@code null} if the device refused or did not answer
     */
    @Override
    public @Nullable PortMapping map(int internalPort, int leaseSeconds) {
        InetAddress local = this.localAddress;
        InetAddress external = this.externalAddress;

        if (local == null || external == null) {
            return null;
        }

        int externalPort = internalPort;
        int lease = leaseSeconds;
        boolean any = false;

        try {
            for (int attempt = 0; attempt < MAXIMUM_ADD_ATTEMPTS; attempt++) {
                SoapAnswer answer = this.callAddMapping(any ? "AddAnyPortMapping" : "AddPortMapping", local, externalPort, internalPort, lease);
                int granted = any ? parseNumber(answer.readValue("NewReservedPort")) : externalPort;

                if (answer.isSuccess() && granted > 0) {
                    return new PortMapping(MappingProtocol.UPNP, this.gateway.getAddress().getAddress(),
                                           new InetSocketAddress(external, granted), internalPort, lease);
                }

                if (answer.errorCode == ERROR_ONLY_PERMANENT_LEASES && lease != PERMANENT_LEASE) {
                    lease = PERMANENT_LEASE;
                } else if (answer.errorCode == ERROR_CONFLICT && !any) {
                    any          = VERSION_2_SERVICE_TYPE.equals(this.serviceType);
                    externalPort = any ? externalPort : DYNAMIC_PORT_MINIMUM + this.random.nextInt(DYNAMIC_PORT_COUNT);
                } else {
                    this.problem = answer.describe();

                    return null;
                }

                this.problem = answer.describe();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            this.problem = "interrupted";
        }

        return null;
    }

    /**
     * Asks the device to extend a mapping it granted with the same external port; a permanent mapping needs no renewal.
     *
     * @param mapping the mapping
     * @return the renewed mapping, or {@code null} if the device refused or did not answer
     */
    @Override
    public @Nullable PortMapping renew(@NotNull PortMapping mapping) {
        InetAddress local = this.localAddress;

        if (local == null) {
            return null;
        }

        if (mapping.isPermanent()) {
            return mapping;
        }

        try {
            SoapAnswer answer = this.callAddMapping("AddPortMapping", local, mapping.getExternalAddress().getPort(), mapping.getInternalPort(),
                                                    this.configuration.getLeaseSeconds());

            if (answer.isSuccess()) {
                return new PortMapping(MappingProtocol.UPNP, mapping.getGateway(),
                                       mapping.getExternalAddress(), mapping.getInternalPort(), this.configuration.getLeaseSeconds());
            }

            this.problem = answer.describe();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            this.problem = "interrupted";
        }

        return null;
    }

    /**
     * Asks the device to delete a mapping it granted ({@code DeletePortMapping}); a release that fails is logged.
     *
     * @param mapping the mapping
     */
    @Override
    public void release(@NotNull PortMapping mapping) {
        try {
            SoapAnswer answer = this.call("DeletePortMapping", "NewRemoteHost", ANY_REMOTE_HOST,
                                          "NewExternalPort", Integer.toString(mapping.getExternalAddress().getPort()),
                                          "NewProtocol", UDP_PROTOCOL);

            if (!answer.isSuccess()) {
                LOGGER.info("BEACON.LINK: port mapping release by UPnP at {0} failed: {1}", this.gateway, answer.describe());
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOGGER.info("BEACON.LINK: port mapping release by UPnP at {0} interrupted", this.gateway);
        }
    }

    private @NotNull SoapAnswer callAddMapping(@NotNull String action, @NotNull InetAddress local, int externalPort, int internalPort,
                                               int leaseSeconds) throws InterruptedException {
        return this.call(action, "NewRemoteHost", ANY_REMOTE_HOST,
                         "NewExternalPort", Integer.toString(externalPort),
                         "NewProtocol", UDP_PROTOCOL,
                         "NewInternalPort", Integer.toString(internalPort),
                         "NewInternalClient", local.getHostAddress(),
                         "NewEnabled", ENABLED,
                         "NewPortMappingDescription", this.configuration.getDescription(),
                         "NewLeaseDuration", Integer.toString(leaseSeconds));
    }

    /**
     * Calls a SOAP action of the chosen service.
     *
     * @param action    the action name
     * @param arguments the argument names and values, alternating, in the order the action declares them
     * @return the answer; a request that fails has status {@code 0}
     * @throws InterruptedException if the thread is interrupted while it waits for the device
     */
    private @NotNull SoapAnswer call(@NotNull String action, @NotNull String @NotNull ... arguments) throws InterruptedException {
        URI control = this.controlUrl;
        String type = this.serviceType;

        if (control == null || type == null) {
            return new SoapAnswer(0, 0, null);
        }

        StringBuilder body = new StringBuilder();

        body.append("<?xml version=\"1.0\"?>\r\n")
            .append("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" ")
            .append("s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>")
            .append("<u:").append(action).append(" xmlns:u=\"").append(type).append("\">");

        for (int index = 0; index + 1 < arguments.length; index += 2) {
            body.append('<').append(arguments[index]).append('>').append(escapeXml(arguments[index + 1]))
                .append("</").append(arguments[index]).append('>');
        }

        body.append("</u:").append(action).append("></s:Body></s:Envelope>\r\n");

        try {
            HttpResponse<InputStream> response = this.http.send(HttpRequest.newBuilder(control)
                                                                           .timeout(Duration.ofMillis(HTTP_TIMEOUT_MILLIS))
                                                                           .header("Content-Type", "text/xml; charset=\"utf-8\"")
                                                                           .header("SOAPAction", "\"" + type + "#" + action + "\"")
                                                                           .POST(HttpRequest.BodyPublishers.ofString(body.toString(),
                                                                                                                     StandardCharsets.UTF_8))
                                                                           .build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] contents = readBody(response);
            Document document = contents.length == 0 ? null : parseDocument(contents);
            String errorCode = document == null ? null : readText(document.getDocumentElement(), "errorCode");

            return new SoapAnswer(response.statusCode(), Math.max(parseNumber(errorCode), 0), document);
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.debug("BEACON.LINK: UPnP {0} failed: {1}", action, exception.getMessage());

            return new SoapAnswer(0, 0, null);
        }
    }

    /**
     * Frees the client's resources: stops its HTTP client.
     */
    @Override
    public void close() {
        this.http.shutdownNow();
    }
}
