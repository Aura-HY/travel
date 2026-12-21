package com.aitravel.backend.travel;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class WeatherController {

	private final WeatherClient weatherClient;

	public WeatherController(WeatherClient weatherClient) {
		this.weatherClient = weatherClient;
	}

	@GetMapping("/weather")
	public WeatherResponse weather(@RequestParam String city, @RequestParam(defaultValue = "3") int days) {
		return weatherClient.forecast(city, days);
	}
}
