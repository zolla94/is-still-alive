package com.example.checkinbot;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "bot")
public record BotProperties(
        String token,
        @DefaultValue("0") long groupChatId,
        @DefaultValue("0") long targetUserId,
        @DefaultValue("Utente") String targetUserName,
        @DefaultValue("24") long checkIntervalHours,
        @DefaultValue("5") long reminderIntervalHours,
        @DefaultValue("state.json") String stateFile
) {
}
