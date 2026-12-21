package com.aitravel.backend.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class WeatherClientTests {

	@Test
	void readsQWeatherCurrentAndForecast() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		try {
			server.createContext("/geo/v2/city/lookup", exchange ->
					respond(exchange, "{\"code\":\"200\",\"location\":[{\"id\":\"101010100\"}]}"));
			server.createContext("/v7/weather/now", exchange ->
					respond(exchange, "{\"code\":\"200\",\"now\":{\"text\":\"晴\",\"temp\":\"20\",\"humidity\":\"40\","
							+ "\"windSpeed\":\"10\",\"windDir\":\"东北风\",\"obsTime\":\"2026-12-21T00:00+08:00\"}}"));
			server.createContext("/v7/weather/3d", exchange ->
					respond(exchange, "{\"code\":\"200\",\"daily\":[{\"fxDate\":\"2026-12-21\",\"tempMax\":\"22\","
							+ "\"tempMin\":\"10\",\"textDay\":\"晴\"}]}"));
			server.start();

			WeatherClient client = new WeatherClient("qweather",
					"http://127.0.0.1:" + server.getAddress().getPort(), "key", "http://unused", "");
			WeatherResponse response = client.forecast("杭州", 3);

			assertTrue(response.available());
			assertEquals("晴", response.current().condition());
			assertEquals(20, response.current().temperature());
			assertEquals(1, response.forecast().size());
			assertEquals(22, response.forecast().get(0).maxTemp());
			assertEquals(10, response.forecast().get(0).minTemp());
		}
		finally {
			server.stop(0);
		}
	}

	@Test
	void degradesWhenKeyMissing() {
		WeatherClient client = new WeatherClient("qweather", "devapi.qweather.com", "",
				"https://api.openweathermap.org/data/2.5", "");
		WeatherResponse response = client.forecast("杭州", 3);
		assertFalse(response.available());
		assertTrue(response.notice().contains("暂不可用"));
	}

	@Test
	void readsOpenWeatherDecimalTemperatures() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		try {
			server.createContext("/weather", exchange ->
					respond(exchange, "{\"weather\":[{\"main\":\"Clouds\"}],\"main\":{\"temp\":20.4,"
							+ "\"feels_like\":21.0,\"humidity\":55,\"pressure\":1010},\"wind\":{\"speed\":3.2}}"));
			server.createContext("/forecast", exchange ->
					respond(exchange, "{\"list\":[{\"dt_txt\":\"2026-12-21 09:00:00\","
							+ "\"main\":{\"temp_max\":22.6,\"temp_min\":10.2},\"weather\":[{\"main\":\"Clouds\"}]}]}"));
			server.start();
			String base = "http://127.0.0.1:" + server.getAddress().getPort();
			WeatherClient client = new WeatherClient("openweather", "unused", "",
					base, "key");

			WeatherResponse response = client.forecast("杭州", 2);
			assertTrue(response.available());
			assertEquals(20, response.current().temperature());
			assertEquals(1, response.forecast().size());
			assertEquals(23, response.forecast().get(0).maxTemp());
			assertEquals(10, response.forecast().get(0).minTemp());
		}
		finally {
			server.stop(0);
		}
	}

	private static void respond(HttpExchange exchange, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.sendResponseHeaders(200, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}
}
