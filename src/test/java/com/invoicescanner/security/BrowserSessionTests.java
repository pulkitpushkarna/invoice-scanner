package com.invoicescanner.security;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import com.invoicescanner.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/** Uses a real server, because MockMvc does not change session ids the way Tomcat does. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { "security.client-id=" + AccessTokens.CLIENT_ID })
@Import(TestcontainersConfiguration.class)
class BrowserSessionTests {

	private static final String PASSWORD = UUID.randomUUID().toString();

	@LocalServerPort
	private int port;

	private final CookieManager cookies = new CookieManager();

	private final HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

	/** API calls sent at the same time would otherwise race for the new id, and sign the user out. */
	@Test
	void signInChangesTheSessionIdAndApiCallsDoNot() throws Exception {
		post("/api/registrations", "application/json",
				"{\"companyName\":\"Acme\",\"name\":\"Admin\",\"email\":\"admin@acme.test\",\"password\":\""
						+ PASSWORD + "\"}",
				null);
		String csrf = send(request("/login/csrf")).body();
		String anonymous = sessionId();
		post("/login", "application/x-www-form-urlencoded",
				"username=admin@acme.test&password=" + PASSWORD + "&_csrf="
						+ URLEncoder.encode(JsonPath.<String>read(csrf, "$.token"), StandardCharsets.UTF_8),
				null);
		String signedIn = sessionId();
		assertThat(signedIn).isNotEqualTo(anonymous);

		String credentials = Base64.getEncoder()
			.encodeToString((AccessTokens.CLIENT_ID + ":" + AccessTokens.CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));
		String token = JsonPath.read(post("/oauth2/token", "application/x-www-form-urlencoded",
				"grant_type=client_credentials&scope=invoices:read", "Basic " + credentials).body(), "$.access_token");
		HttpResponse<String> invoices = send(request("/api/invoices").header("Authorization", "Bearer " + token));
		assertThat(invoices.statusCode()).isEqualTo(200);
		assertThat(sessionId()).isEqualTo(signedIn);
	}

	private String sessionId() {
		return cookies.getCookieStore()
			.getCookies()
			.stream()
			.filter(cookie -> cookie.getName().equals("JSESSIONID"))
			.findFirst()
			.orElseThrow()
			.getValue();
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
	}

	private HttpResponse<String> post(String path, String type, String body, String authorization) throws Exception {
		HttpRequest.Builder request = request(path).header("Content-Type", type).POST(BodyPublishers.ofString(body));
		return send(authorization == null ? request : request.header("Authorization", authorization));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return browser.send(request.build(), BodyHandlers.ofString());
	}

}
