package org.example;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public class WeatherService {
    private static final String API_KEY = System.getenv("OPENWEATHER_API_KEY"); // Set it in the environment, never in the code
    private static final String FORECAST_URL = "http://api.openweathermap.org/data/2.5/forecast?q=%s&units=metric&appid=%s";
    private static final String WEATHER_URL = "http://api.openweathermap.org/data/2.5/weather?q=%s&units=metric&appid=%s";
    private static final Logger logger = LoggerFactory.getLogger(WeatherService.class);
    private OkHttpClient client;

    public WeatherService() {
        client = new OkHttpClient();
    }

    public String getWeather(String city) {
        return fetchWeatherData(String.format(WEATHER_URL, city, API_KEY), city);
    }

    public String getTomorrowWeather(String city) {
        String url = String.format(FORECAST_URL, city, API_KEY);
        try (Response response = client.newCall(new Request.Builder().url(url).build()).execute()) {
            if (!response.isSuccessful()) {
                return "It was not possible to get data on tomorrow's forecast.";
            }

            String jsonData = response.body().string();
            JsonObject jsonObject = JsonParser.parseString(jsonData).getAsJsonObject();

            // We get tomorrow's forecast (usually an 8-hour interval for the forecast)
            JsonObject tomorrowForecast = jsonObject.getAsJsonArray("list").get(8).getAsJsonObject();
            String date = tomorrowForecast.get("dt_txt").getAsString().split(" ")[0];
            String weatherDescription = tomorrowForecast.getAsJsonArray("weather").get(0).getAsJsonObject().get("description").getAsString();
            double temperature = tomorrowForecast.getAsJsonObject("main").get("temp").getAsDouble();

            return String.format("Tomorrow's forecast (%s) в %s:\n🌤 Description: %s\n🌡 Temperature: %.1f°C", date, city, weatherDescription, temperature);

        } catch (IOException e) {
            return "There was an error when receiving tomorrow's forecast data.";
        }
    }

    public String getWeeklyForecast(String city) {
        String url = String.format(FORECAST_URL, city, API_KEY);
        try (Response response = client.newCall(new Request.Builder().url(url).build()).execute()) {
            if (!response.isSuccessful()) {
                logger.error("Failed to get weekly forecast for {}: {}", city, response);
                return "Failed to get weekly forecast for " + city;
            }

            String jsonData = response.body().string();
            JsonObject jsonObject = JsonParser.parseString(jsonData).getAsJsonObject();

            StringBuilder forecast = new StringBuilder("🌍 Weekly forecast for " + city + ":\n");
            Set<String> processedDays = new HashSet<>();

            for (int i = 0; i < jsonObject.getAsJsonArray("list").size(); i++) {
                JsonObject dayForecast = jsonObject.getAsJsonArray("list").get(i).getAsJsonObject();
                String date = dayForecast.get("dt_txt").getAsString().split(" ")[0];
                String time = dayForecast.get("dt_txt").getAsString().split(" ")[1];

                if (!time.startsWith("12:00:00")) continue;  // We're only taking the midday forecast

                if (processedDays.contains(date)) {
                    continue;
                }
                processedDays.add(date);

                String weatherDescription = dayForecast.getAsJsonArray("weather").get(0).getAsJsonObject().get("description").getAsString();
                double temperature = dayForecast.getAsJsonObject("main").get("temp").getAsDouble();

                forecast.append(String.format("📅 %s - %s\n🌡 Temperature: %.1f°C\n\n", date, weatherDescription, temperature));
            }

            return forecast.toString();

        } catch (IOException e) {
            logger.error("Error fetching weekly forecast for {}: {}", city, e.getMessage());
            return "An error occurred while fetching the weekly forecast for " + city + ".";
        }
    }

    private String fetchWeatherData(String url, String city) {
        try (Response response = client.newCall(new Request.Builder().url(url).build()).execute()) {
            // Checking 404 response code (city not found)
            if (response.code() == 404) {
                return "⚠️ Sorry, I couldn't find the weather for '" + city + "'. Please check the city name and try again.";
            }

            // Checking for other unsuccessful requests
            if (!response.isSuccessful()) {
                logger.error("Failed to get weather data for {}: {}", city, response);
                return "Sorry, I couldn't get weather data for " + city + ". Please try again later.";
            }

            // If the request is successful, process the data
            String jsonData = response.body().string();
            JsonObject jsonObject = JsonParser.parseString(jsonData).getAsJsonObject();

            String weatherDescription = jsonObject.getAsJsonArray("weather").get(0).getAsJsonObject().get("description").getAsString();
            double temperature = jsonObject.getAsJsonObject("main").get("temp").getAsDouble();
            int humidity = jsonObject.getAsJsonObject("main").get("humidity").getAsInt();
            double windSpeed = jsonObject.getAsJsonObject("wind").get("speed").getAsDouble();

            String responseFormat = "Weather in %s:\n🌤 Description: %s\n🌡 Temperature: %.1f°C\n💧 Humidity: %d%%\n💨 Wind speed: %.1f m/s\n";
            return String.format(responseFormat, city, weatherDescription, temperature, humidity, windSpeed);

        } catch (IOException e) {
            logger.error("Error fetching weather data for {}: {}", city, e.getMessage());
            return "An error occurred while trying to fetch the weather data for " + city + ".";
        }
    }

    @FunctionalInterface
    public interface WeatherCommand {
        String execute(String city);
    }
}
