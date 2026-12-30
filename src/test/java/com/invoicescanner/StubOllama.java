package com.invoicescanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A local HTTP server that answers /api/chat like Ollama, with a reply chosen by each test. */
public final class StubOllama implements AutoCloseable {

	private static final JsonMapper MAPPER = new JsonMapper();

	private final HttpServer server;

	private volatile int status;

	private volatile String body;

	private volatile String nextBody;

	private volatile Duration delay;

	private volatile JsonNode lastRequest;

	private final AtomicInteger requests = new AtomicInteger();

	public StubOllama() {
		try {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/api/chat", exchange -> {
			requests.incrementAndGet();
			lastRequest = MAPPER.readTree(exchange.getRequestBody().readAllBytes());
			try {
				Thread.sleep(delay);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			if (nextBody != null) {
				body = nextBody;
				nextBody = null;
			}
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		answer("{}");
	}

	public String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	public void answer(String content) {
		answer(content, "stop");
	}

	public void answer(String content, String doneReason) {
		respond(200, MAPPER.writeValueAsString(MAPPER.createObjectNode()
			.put("done_reason", doneReason)
			.set("message", MAPPER.createObjectNode().put("role", "assistant").put("content", content))));
	}

	/** Answers the first request with one reply and later requests with another. */
	public void answerInTurn(String first, String later) {
		answer(later);
		String laterBody = body;
		answer(first);
		nextBody = laterBody;
	}

	public void respond(int status, String body) {
		this.status = status;
		this.body = body;
		this.nextBody = null;
		this.delay = Duration.ZERO;
	}

	public void delay(Duration delay) {
		this.delay = delay;
	}

	public int requests() {
		return requests.get();
	}

	public JsonNode lastRequest() {
		return lastRequest;
	}

	@Override
	public void close() {
		server.stop(0);
	}

}
