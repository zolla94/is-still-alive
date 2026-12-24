package com.example.checkinbot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.longpolling.util.LongPollingSingleThreadUpdateConsumer;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.ParseMode;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;

@Component
public class CheckInBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(CheckInBot.class);
    private static final String CALLBACK_CHECK = "daily_check";

    private final BotProperties props;
    private final StateRepository stateRepository;
    private final TaskScheduler taskScheduler;
    private final TelegramClient telegramClient;

    private ScheduledFuture<?> deadlineTask;
    private ScheduledFuture<?> reminderTask;

    public CheckInBot(BotProperties props, StateRepository stateRepository, TaskScheduler taskScheduler) {
        this.props = props;
        this.stateRepository = stateRepository;
        this.taskScheduler = taskScheduler;
        this.telegramClient = new OkHttpTelegramClient(props.token());
    }

    @Override
    public String getBotToken() {
        return props.token();
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return this;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!isConfigured()) {
            log.warn("Bot avviato in modalità setup: invia /info nel gruppo per ottenere Chat ID e User ID.");
            return;
        }
        scheduleJobs(stateRepository.load());
        log.info("Job schedulati correttamente (scadenza: {}h, promemoria: {}h).",
                props.checkIntervalHours(), props.reminderIntervalHours());
    }

    @Override
    public void consume(Update update) {
        if (update.hasCallbackQuery()) {
            handleCallback(update.getCallbackQuery());
            return;
        }

        if (update.hasMessage() && update.getMessage().hasText()) {
            Message msg = update.getMessage();
            String text = msg.getText().trim();

            if (isCommand(text, "/info")) {
                handleInfo(msg);
            } else if (isCommand(text, "/status")) {
                handleStatus(msg);
            }
        }
    }

    // ================= COMANDI E CALLBACK =================

    private void handleInfo(Message msg) {
        String text = """
                🆔 <b>Chat ID:</b> <code>%d</code>
                👤 <b>Tuo User ID:</b> <code>%d</code>"""
                .formatted(msg.getChatId(), msg.getFrom().getId());

        sendMessage(msg.getChatId(), text, null);
    }

    private void handleStatus(Message msg) {
        if (!isConfigured()) {
            sendMessage(msg.getChatId(),
                    "⚠️ Configura prima <code>group-chat-id</code> e <code>target-user-id</code> (usa /info).",
                    null);
            return;
        }

        Instant now = Instant.now();
        CheckState state = stateRepository.load();
        Duration remaining = getRemainingTime(state, now);

        String statusLine = !remaining.isNegative() && !remaining.isZero()
                ? "⏳ Tempo rimanente: <b>" + formatDuration(remaining) + "</b>"
                : "🚨 Scaduto da: <b>" + formatDuration(remaining.abs()) + "</b>";

        String text = """
                📊 <b>Stato Check-in</b> (%s)
                %s

                %s"""
                .formatted(mentionTarget(), statusLine, DualTimezoneFormatter.format(now));
        sendMessage(msg.getChatId(), text, buildCheckKeyboard());
    }

    private void handleCallback(CallbackQuery query) {
        if (!CALLBACK_CHECK.equals(query.getData())) {
            return;
        }

        if (!query.getFrom().getId().equals(props.targetUserId())) {
            answerCallback(query.getId(), "⛔ Solo " + props.targetUserName() + " può fare questo check-in!", true);
            return;
        }

        Instant now = Instant.now();
        CheckState newState = new CheckState(now.getEpochSecond(), false);
        stateRepository.save(newState);
        scheduleJobs(newState);

        answerCallback(query.getId(), "✅ Check-in registrato! Timer resettato a " + props.checkIntervalHours() + " ore.", false);
        removeInlineKeyboard(query);

        String text = """
                ✅ %s ha completato il check-in giornaliero!
                ⏳ Timer resettato: prossima scadenza tra <b>%d ore</b>.

                %s"""
                .formatted(mentionTarget(), props.checkIntervalHours(), DualTimezoneFormatter.format(now));

        sendMessage(props.groupChatId(), text, null);
    }

    // ================= SCHEDULING =================

    private synchronized void scheduleJobs(CheckState state) {
        if (deadlineTask != null) {
            deadlineTask.cancel(false);
        }
        if (reminderTask != null) {
            reminderTask.cancel(false);
        }

        Instant now = Instant.now();
        long elapsedSec = Math.max(0, now.getEpochSecond() - state.lastCheckEpochSec());
        long checkIntervalSec = Duration.ofHours(props.checkIntervalHours()).getSeconds();
        long reminderIntervalSec = Duration.ofHours(props.reminderIntervalHours()).getSeconds();

        // 1. Allarme al termine delle 24 ore (se non ancora inviato)
        if (!state.alertSent()) {
            long delayToDeadline = Math.max(1, checkIntervalSec - elapsedSec);
            deadlineTask = taskScheduler.schedule(
                    this::sendDeadlineAlert,
                    now.plusSeconds(delayToDeadline)
            );
        }

        // 2. Promemoria periodico ogni 5 ore
        long delayToNextReminder = reminderIntervalSec - (elapsedSec % reminderIntervalSec);
        reminderTask = taskScheduler.scheduleAtFixedRate(
                this::sendReminder,
                now.plusSeconds(Math.max(1, delayToNextReminder)),
                Duration.ofSeconds(reminderIntervalSec)
        );
    }

    private void sendReminder() {
        Instant now = Instant.now();
        CheckState state = stateRepository.load();
        Duration remaining = getRemainingTime(state, now);

        String text;
        if (!remaining.isNegative() && !remaining.isZero()) {
            text = """
                    ⏰ <b>Promemoria check-in</b> per %s!
                    Tempo rimasto prima della scadenza: <b>%s</b>.

                    %s"""
                    .formatted(mentionTarget(), formatDuration(remaining), DualTimezoneFormatter.format(now));
        } else {
            text = """
                    🚨 <b>SOLLECITO!</b> %s è in ritardo di <b>%s</b> sul check-in giornaliero!

                    %s"""
                    .formatted(mentionTarget(), formatDuration(remaining.abs()), DualTimezoneFormatter.format(now));
        }

        sendMessage(props.groupChatId(), text, buildCheckKeyboard());
    }

    private synchronized void sendDeadlineAlert() {
        Instant now = Instant.now();
        CheckState state = stateRepository.load();
        if (state.alertSent() || getRemainingTime(state, now).getSeconds() > 5) {
            return;
        }

        stateRepository.save(new CheckState(state.lastCheckEpochSec(), true));

        String text = """
                🚨 <b>%d ORE SCADUTE!</b>
                %s non ha effettuato il check-in giornaliero!

                %s"""
                .formatted(props.checkIntervalHours(), mentionTarget(), DualTimezoneFormatter.format(now));

        sendMessage(props.groupChatId(), text, buildCheckKeyboard());
    }

    // ================= HELPER TELEGRAM =================

    private void sendMessage(long chatId, String htmlText, InlineKeyboardMarkup keyboard) {
        SendMessage message = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text(htmlText)
                .parseMode(ParseMode.HTML)
                .replyMarkup(keyboard)
                .build();
        try {
            telegramClient.execute(message);
        } catch (TelegramApiException e) {
            log.error("Errore invio messaggio su chat {}", chatId, e);
        }
    }

    private void answerCallback(String callbackId, String text, boolean showAlert) {
        AnswerCallbackQuery answer = AnswerCallbackQuery.builder()
                .callbackQueryId(callbackId)
                .text(text)
                .showAlert(showAlert)
                .build();
        try {
            telegramClient.execute(answer);
        } catch (TelegramApiException e) {
            log.error("Errore risposta callback {}", callbackId, e);
        }
    }

    private void removeInlineKeyboard(CallbackQuery query) {
        if (query.getMessage() == null) {
            return;
        }
        EditMessageReplyMarkup edit = EditMessageReplyMarkup.builder()
                .chatId(String.valueOf(query.getMessage().getChatId()))
                .messageId(query.getMessage().getMessageId())
                .build();
        try {
            telegramClient.execute(edit);
        } catch (TelegramApiException e) {
            log.debug("Pulsante già rimosso o messaggio non modificabile.");
        }
    }

    private InlineKeyboardMarkup buildCheckKeyboard() {
        InlineKeyboardButton button = InlineKeyboardButton.builder()
                .text("✅ Fai il Check-in")
                .callbackData(CALLBACK_CHECK)
                .build();
        return InlineKeyboardMarkup.builder()
                .keyboardRow(new InlineKeyboardRow(button))
                .build();
    }

    // ================= UTILITY =================

    private boolean isConfigured() {
        return props.groupChatId() != 0 && props.targetUserId() != 0;
    }

    private boolean isCommand(String text, String command) {
        return text.equals(command) || text.startsWith(command + "@") || text.startsWith(command + " ");
    }

    private Duration getRemainingTime(CheckState state, Instant now) {
        Instant deadline = Instant.ofEpochSecond(state.lastCheckEpochSec())
                .plus(Duration.ofHours(props.checkIntervalHours()));
        return Duration.between(now, deadline);
    }

    private String formatDuration(Duration duration) {
        long totalMinutes = Math.max(0, duration.toMinutes());
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        return hours + "h " + minutes + "m";
    }

    private String mentionTarget() {
        return "<a href=\"tg://user?id=" + props.targetUserId() + "\">" + escapeHtml(props.targetUserName()) + "</a>";
    }

    private String escapeHtml(String input) {
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
