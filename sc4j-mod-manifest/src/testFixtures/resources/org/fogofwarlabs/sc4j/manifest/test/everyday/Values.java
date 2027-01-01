package demo;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Uses digests, numbers, dates, addresses, patterns, collections and memory of an arena.
 */
final class Values {
    static String run() throws GeneralSecurityException {
        byte[] key = new byte[16];
        Mac code = Mac.getInstance("HmacSHA256");
        Matcher matcher = Pattern.compile("(\\d+)").matcher("a12");
        DecimalFormat format = new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ROOT));

        new SecureRandom().nextBytes(key);
        code.init(new SecretKeySpec(key, "HmacSHA256"));
        matcher.find();

        int memory;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment segment = arena.allocate(ValueLayout.JAVA_INT, 4);

            segment.set(ValueLayout.JAVA_INT, 0, 9);
            memory = segment.get(ValueLayout.JAVA_INT, 0);
        }

        return String.join(" ", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[1])).substring(0, 6),
                           Integer.toString(code.doFinal(key).length), matcher.group(1), URI.create("http://localhost:1/").getHost(),
                           new BigDecimal("1.5").multiply(BigDecimal.TEN).toString(), BigInteger.TWO.pow(70).toString(), format.format(1.25),
                           URLEncoder.encode("a b", StandardCharsets.UTF_8), Integer.toString(UUID.nameUUIDFromBytes(key).version()),
                           List.of(3, 1, 2).stream().sorted(Comparator.reverseOrder()).map(String::valueOf).collect(Collectors.joining(",")),
                           Integer.toString(BitSet.valueOf(new long[]{5}).cardinality()), LocalDate.of(2026, 1, 2).format(DateTimeFormatter.ISO_DATE),
                           Boolean.toString(Instant.now().isAfter(Instant.EPOCH) && System.nanoTime() != 0), Integer.toString(memory));
    }

    private Values() {
    }
}
