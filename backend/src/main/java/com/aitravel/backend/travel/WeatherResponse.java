package com.aitravel.backend.travel;

import java.util.List;

public record WeatherResponse(
		String city,
		boolean available,
		CurrentWeather current,
		List<DailyWeather> forecast,
		String notice) {

	public record CurrentWeather(String condition, Integer temperature, Integer humidity,
			Integer windSpeed, String windDirection, String updateTime) {
	}

	public record DailyWeather(String date, Integer maxTemp, Integer minTemp, String condition) {
	}
}
