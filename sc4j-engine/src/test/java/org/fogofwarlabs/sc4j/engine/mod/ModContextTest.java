package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests the current locale of a run's context and the listeners of its changes.
 */
final class ModContextTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "plain", "name": {"en": "Plain"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.PlainMod"}
                                                    """.formatted(EngineVersion.CURRENT);

    private static final class PlainMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        }

        @Override
        public void close() {
        }
    }


    @Test
    void set_locale_should_change_the_current_locale_and_tell_the_listeners_in_order(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                              ModException,
                                                                                                                              IOException,
                                                                                                                              SettingValuesException {
        try (ModHost host = TestModHost.open(ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), new PlainMod(), directory)) {
            ModContext context = host.getRun().getContext();
            List<String> heard = new ArrayList<>();
            ModContext.LocaleListener first = locale -> heard.add("first " + locale);
            ModContext.LocaleListener second = locale -> heard.add("second " + locale);

            context.addLocaleListener(first);
            context.addLocaleListener(second);
            context.setLocale(Locale.of(TestModHost.LOCALE.getLanguage()));

            Assertions.assertEquals(TestModHost.LOCALE, context.getLocale(), "the run starts in the user's locale");
            Assertions.assertEquals(List.of(), heard, "an equal locale changes nothing");

            context.setLocale(Locale.KOREAN);

            Assertions.assertEquals(Locale.KOREAN, context.getLocale());
            Assertions.assertEquals(List.of("first ko", "second ko"), heard);

            context.removeLocaleListener(first);
            context.setLocale(Locale.ENGLISH);

            Assertions.assertEquals(List.of("first ko", "second ko", "second en"), heard, "a removed listener hears no change");
        }
    }
}
