package org.example.bot;

        import org.example.WeatherService;
        import org.telegram.telegrambots.bots.TelegramLongPollingBot;
        import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
        import org.telegram.telegrambots.meta.api.objects.Update;
        import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
        import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardButton;
        import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;
        import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
        import org.slf4j.Logger;
        import org.slf4j.LoggerFactory;

        import java.time.Duration;
        import java.time.LocalDateTime;
        import java.time.LocalTime;
        import java.time.format.DateTimeParseException;
        import java.util.HashMap;
        import java.util.List;
        import java.util.Map;
        import java.util.concurrent.Executors;
        import java.util.concurrent.ScheduledExecutorService;
        import java.util.concurrent.TimeUnit;
public class TelegramBot extends TelegramLongPollingBot {
    private static final Logger logger = LoggerFactory.getLogger(TelegramBot.class);
    private WeatherService weatherService;
    private Map<String, String> cityCache;  // Cache the last request for each user
    private Map<String, String> notificationTimes = new HashMap<>();  // Storing notification times for users
    private ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);


    public TelegramBot() {
        this.weatherService = new WeatherService();
        this.cityCache = new HashMap<>();
    }

    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasMessage() && update.getMessage().hasText()) {
            String chatId = update.getMessage().getChatId().toString();
            String receivedText = update.getMessage().getText().trim();
            SendMessage sendMessage = new SendMessage();
            sendMessage.setChatId(chatId);
            sendMessage.setReplyMarkup(createMainMenuKeyboard()); // Adding a keyboard menu

            // Command processing
            try {
                processCommand(receivedText, sendMessage, chatId);
            } catch (Exception e) {
                logger.error("Error processing command: {}", receivedText, e);
                sendMessage.setText("An error occurred while processing your command.");
            }

            try {
                this.execute(sendMessage);
            } catch (TelegramApiException e) {
                logger.error("Error sending message: {}", sendMessage, e);
            }
        }
    }

    private ReplyKeyboardMarkup createMainMenuKeyboard() {
        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);

        KeyboardRow row1 = new KeyboardRow();
        row1.add(new KeyboardButton("/weather🌤"));
        row1.add(new KeyboardButton("/tomorrow🌤"));

        KeyboardRow row2 = new KeyboardRow();
        row2.add(new KeyboardButton("/week📅"));
        row2.add(new KeyboardButton("/setcity🌍"));

        KeyboardRow row3 = new KeyboardRow();
        row3.add(new KeyboardButton("/setnotification🔔"));
        row3.add(new KeyboardButton("/help❓"));

        keyboardMarkup.setKeyboard(List.of(row1, row2, row3));
        return keyboardMarkup;
    }

    private void processCommand(String receivedText, SendMessage sendMessage, String chatId) {
        if (receivedText.startsWith("/start")) {
            sendMessage.setText("Hello! I'm your bot. Use /help to get a description of all commands.");
        } else if (receivedText.startsWith("/help")) {
            sendMessage.setText("Here are the available commands:\n" +
                    "/start - Start the bot\n" +
                    "/help - Get help about commands\n" +
                    "/weather [city] - Get the weather in a city\n" +
                    "/tomorrow [city] - Get the weather in a city tomorrow\n" +
                    "/week [city] - Get this week's weather forecast\n" +
                    "/setcity [city] - Set a default city for easier commands\n" +
                    "/setnotification [time] - Specify the time in HH:mm format to receive daily notifications");
        } else if (receivedText.startsWith("/weather")) {
            handleWeatherCommand(receivedText, sendMessage, weatherService::getWeather, chatId);
        } else if (receivedText.startsWith("/tomorrow")) {
            handleWeatherCommand(receivedText, sendMessage, weatherService::getTomorrowWeather, chatId);
        } else if (receivedText.startsWith("/week")) {
            handleWeatherCommand(receivedText, sendMessage, weatherService::getWeeklyForecast, chatId);
        } else if (receivedText.startsWith("/setcity")) {
            String[] parts = receivedText.split(" ", 2);
            if (parts.length < 2 || parts[1].trim().isEmpty()) {
                sendMessage.setText("❗ Please specify a valid city name. Example: /setcity London");
            } else {
                String city = parts[1].trim();
                cityCache.put(chatId, city);
                sendMessage.setText("🌍 Default city set to: " + city);
            }
        } else if (receivedText.startsWith("/setnotification")) {
            String[] parts = receivedText.split(" ", 2);
            if (parts.length < 2 || !isValidTimeFormat(parts[1].trim())) {
                sendMessage.setText("❗ Please specify a valid time in HH:mm format. Example: /setnotification 08:00");
            } else {
                String time = parts[1].trim();
                notificationTimes.put(chatId, time);
                sendMessage.setText("🔔 Daily weather notifications set for " + time);
                scheduleDailyNotification(chatId, time);  // Scheduling a notification
            }
        } else {
            sendMessage.setText("Unknown command. Use /help to see available commands.");
        }
    }

    private boolean isValidTimeFormat(String time) {
        try {
            LocalTime.parse(time);  // Checking the time format
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private void scheduleDailyNotification(String chatId, String time) {
        String[] timeParts = time.split(":");
        int hour = Integer.parseInt(timeParts[0]);
        int minute = Integer.parseInt(timeParts[1]);

        // Calculate delay until the next notification
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nextNotification = now.withHour(hour).withMinute(minute).withSecond(0);

        if (now.isAfter(nextNotification)) {
            nextNotification = nextNotification.plusDays(1);  // If the current time has already elapsed
        }

        long initialDelay = Duration.between(now, nextNotification).getSeconds();
        long period = TimeUnit.DAYS.toSeconds(1);  // Repeat every 24 hours

        scheduler.scheduleAtFixedRate(() -> {
            sendDailyWeatherNotification(chatId);
        }, initialDelay, period, TimeUnit.SECONDS);
    }

    private void sendDailyWeatherNotification(String chatId) {
        String city = cityCache.getOrDefault(chatId, null);
        if (city == null) {
            SendMessage message = new SendMessage();
            message.setChatId(chatId);
            message.setText("❗ Please set a default city with /setcity to receive daily notifications.");
            try {
                this.execute(message);
            } catch (TelegramApiException e) {
                logger.error("Error sending daily notification: {}", e.getMessage());
            }
            return;
        }

        String weatherInfo = weatherService.getWeather(city);
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText("🔔 Daily weather update for " + city + ":\n" + weatherInfo);

        try {
            this.execute(message);
        } catch (TelegramApiException e) {
            logger.error("Error sending daily notification: {}", e.getMessage());
        }
    }

    private void handleWeatherCommand(String receivedText, SendMessage sendMessage, WeatherService.WeatherCommand command, String chatId) {
        String[] parts = receivedText.split(" ", 2);
        String city;

        // If no city is specified, we use the cached city
        if (parts.length < 2 || parts[1].trim().isEmpty()) {
            city = cityCache.getOrDefault(chatId, null);
            if (city == null) {
                sendMessage.setText("❗ Please specify a valid city name or set a default city with /setcity.");
                return;
            }
        } else {
            city = parts[1].trim();
        }

        String weatherInfo = command.execute(city);

        if (weatherInfo.contains("error") || weatherInfo.contains("Failed")) {
            sendMessage.setText("⚠️ Sorry, I couldn't find the weather for '" + city + "'. Please check the city name and try again.");
        } else {
            sendMessage.setText(weatherInfo);
        }
    }

    @Override
    public String getBotUsername() {
        return "garvis8_bot";  // !!! INSERT THE NAME OF YOUR BOT !!!
    }

    @Override
    public String getBotToken() {
        return System.getenv("TELEGRAM_BOT_TOKEN");  // Set it in the environment, never in the code
    }
}
