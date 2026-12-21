package com.aitravel.backend.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TravelMapClientTests {

	@Test
	void geocodesAndRoutes() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		try {
			server.createContext("/geocode/geo", exchange ->
					respond(exchange, "{\"status\":\"1\",\"geocodes\":[{\"location\":\"120.1,30.2\"}]}"));
			server.createContext("/direction/walking", exchange ->
					respond(exchange, "{\"status\":\"1\",\"route\":{\"paths\":[{\"duration\":\"120\",\"distance\":\"1000\"}]}}"));
			server.start();
			String base = "http://127.0.0.1:" + server.getAddress().getPort();
			TravelMapClient client = new TravelMapClient("key", base);

			TravelMapClient.MapPoint point = client.geocode("西湖", "杭州");
			assertEquals(30.2, point.latitude(), 0.0001);
			assertEquals(120.1, point.longitude(), 0.0001);

			TravelMapClient.RouteInfo route = client.route(30.0, 120.0, 30.2, 120.1, "walking", "杭州");
			assertEquals(2, route.durationMinutes());
			assertEquals(1000L, route.distanceMeters());
			assertTrue(client.configured());
		}
		finally {
			server.stop(0);
		}
	}

	@Test
	void degradesWithoutKey() {
		TravelMapClient client = new TravelMapClient("", "http://127.0.0.1:1");
		assertFalse(client.configured());
		assertNull(client.geocode("西湖", "杭州"));
		assertNull(client.route(30.0, 120.0, 30.2, 120.1, "walking", "杭州"));
	}

	private static void respond(HttpExchange exchange, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.sendResponseHeaders(200, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}
}
