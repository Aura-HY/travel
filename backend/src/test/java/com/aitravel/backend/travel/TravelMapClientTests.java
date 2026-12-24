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
import java.util.List;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import org.junit.jupiter.api.Test;

class TravelMapClientTests {

	@Test
	void geocodesAndRoutes() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		try {
			server.createContext("/geocode/geo", exchange ->
					respond(exchange, "{\"status\":\"1\",\"geocodes\":[{\"location\":\"120.1,30.2\"}]}"));
			server.createContext("/direction/walking", exchange ->
					respond(exchange, "{\"status\":\"1\",\"route\":{\"paths\":[{\"duration\":\"120\",\"distance\":\"1000\",\"steps\":[{\"polyline\":\"120.1,30.2;120.2,30.3\",\"tmcs\":[{\"polyline\":\"1,1;2,2\"}]}]}]}}"));
			server.createContext("/direction/transit/integrated", exchange ->
					respond(exchange, "{\"status\":\"1\",\"route\":{\"transits\":[{\"duration\":\"120\",\"segments\":[{\"walking\":{\"distance\":\"100\"},\"bus\":{\"buslines\":[{\"polyline\":\"120.1,30.2;120.2,30.3\"}]}}]}]}}"));
			server.createContext("/staticmap", exchange -> {
				byte[] image = new byte[] { (byte) 0x89, 0x50, 0x4e, 0x47, 13, 10, 26, 10 };
				exchange.getResponseHeaders().set("Content-Type", "image/png");
				exchange.sendResponseHeaders(200, image.length);
				exchange.getResponseBody().write(image);
				exchange.close();
			});
			server.start();
			String base = "http://127.0.0.1:" + server.getAddress().getPort();
			TravelMapClient client = new TravelMapClient("key", base);

			TravelMapClient.MapPoint point = client.geocode("西湖", "杭州");
			assertEquals(30.2, point.latitude(), 0.0001);
			assertEquals(120.1, point.longitude(), 0.0001);

			TravelMapClient.RouteInfo route = client.route(30.0, 120.0, 30.2, 120.1, "walking", "杭州");
			assertEquals(2, route.durationMinutes());
			assertEquals(1000L, route.distanceMeters());
			assertEquals(2, route.geometry().get(0).size());
			assertEquals(1, route.geometry().size(), "不得混入路况分段或备选路线");
			assertEquals(120.1, route.geometry().get(0).get(0).longitude(), 0.0001);
			assertTrue(client.route(30.0, 120.0, 30.2, 120.1, "transit", "杭州").geometry().isEmpty(), "公交步行段缺失时不能画不完整轨迹");
			assertEquals(8, client.staticMap(List.of(point), route.geometry(), 0).length);
			assertNull(client.staticMap(List.of(new TravelMapClient.MapPoint(91, 120)), List.of(), 0));
			assertTrue(client.configured());
		}
		finally {
			server.stop(0);
		}
	}

	@Test
	void stopsWaitingWhenImageBodyStalls() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		try {
			server.createContext("/staticmap", exchange -> {
				exchange.getResponseHeaders().set("Content-Type", "image/png");
				exchange.sendResponseHeaders(200, 100);
				exchange.getResponseBody().write(new byte[] { (byte) 0x89, 0x50, 0x4e, 0x47 });
				exchange.getResponseBody().flush();
				try { Thread.sleep(14000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
				exchange.close();
			});
			server.start();
			TravelMapClient client = new TravelMapClient("key", "http://127.0.0.1:" + server.getAddress().getPort());
			assertTimeout(Duration.ofSeconds(14), () -> assertNull(client.staticMap(List.of(new TravelMapClient.MapPoint(30, 120)), List.of(), 0)));
		} finally { server.stop(0); }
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
