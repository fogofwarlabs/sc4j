package demo;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.Formatter;
import java.util.Locale;
import java.util.Properties;
import java.util.Scanner;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Uses streams, buffers, archives, text formats, a logger, system properties and a resource of the own jar.
 */
final class Streams {
    private static final VarHandle INTEGERS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);

    static String run() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("a"));
            zip.write("hello".getBytes(StandardCharsets.UTF_8));
        }

        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            zip.getNextEntry();
            bytes.reset();
            zip.transferTo(bytes);
        }

        StringWriter trace = new StringWriter();
        PrintStream print = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        String line;

        try (PrintWriter writer = new PrintWriter(trace)) {
            new IllegalStateException("x").printStackTrace(writer);
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes.toByteArray()), StandardCharsets.UTF_8))) {
            line = reader.readLine();
        }

        print.println(line);

        Properties properties = new Properties();
        Formatter formatter = new Formatter(new StringBuilder(), Locale.ROOT);
        CRC32 checksum = new CRC32();

        properties.load(new StringReader("a=b"));
        formatter.format("%x", 255);
        checksum.update(bytes.toByteArray());
        new DataOutputStream(bytes).writeUTF("x");
        new ObjectOutputStream(new ByteArrayOutputStream()).writeObject("saved");

        ByteBuffer buffer = ByteBuffer.allocateDirect(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);

        try (ReadableByteChannel channel = Channels.newChannel(new ByteArrayInputStream(new byte[]{1, 0, 0, 0}))) {
            channel.read(buffer);
        }

        Logger logger = Logger.getLogger("demo");

        logger.setUseParentHandlers(false);
        logger.addHandler(new StreamHandler(new ByteArrayOutputStream(), new SimpleFormatter()));
        logger.info(System.getProperty("os.name") + Integer.getInteger("demo", 3));

        try (InputStream text = Everyday.class.getResourceAsStream("/demo/text.txt"); Scanner scanner = new Scanner("1 2")) {
            return new String(text.readAllBytes(), StandardCharsets.UTF_8).strip() + " " + line + " " + properties + " " + formatter + " " +
                   buffer.flip().getInt() + " " + (int) INTEGERS.get(new byte[]{2, 0, 0, 0}, 0) + " " + scanner.nextInt() + " " +
                   (checksum.getValue() != 0) + " " + trace.toString().startsWith("java.lang.IllegalStateException: x");
        }
    }

    private Streams() {
    }
}
