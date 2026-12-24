package com.example.checkinbot;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class DualTimezoneFormatter {

    private static final ZoneId ITALY_ZONE = ZoneId.of("Europe/Rome");
    private static final ZoneId COLOMBIA_ZONE = ZoneId.of("America/Bogota");
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ITALIAN);
    private static final DateTimeFormatter ZONE_FORMATTER =
            DateTimeFormatter.ofPattern("z", Locale.ITALIAN);

    private DualTimezoneFormatter() {
    }

    public static String format(Instant instant) {
        ZonedDateTime italyTime = instant.atZone(ITALY_ZONE);
        ZonedDateTime colombiaTime = instant.atZone(COLOMBIA_ZONE);

        return """
                🇮🇹 Italia: <b>%s</b> (%s)
                🇨🇴 Colombia: <b>%s</b> (%s)"""
                .formatted(
                        italyTime.format(DATE_TIME_FORMATTER),
                        italyTime.format(ZONE_FORMATTER),
                        colombiaTime.format(DATE_TIME_FORMATTER),
                        colombiaTime.format(ZONE_FORMATTER)
                );
    }
}
