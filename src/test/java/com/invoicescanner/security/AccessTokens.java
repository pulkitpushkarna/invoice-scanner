package com.invoicescanner.security;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Gets real tokens from the app's own token endpoint. */
public final class AccessTokens {

	public static final String CLIENT_ID = "test-client";

	/** New for every run, and given to the app by the test configuration. */
	public static final String CLIENT_SECRET = UUID.randomUUID().toString();

	private AccessTokens() {
	}

	/** Returns the value of an Authorization header. */
	public static String bearer(MockMvc mvc, String scope) throws Exception {
		String body = mvc
			.perform(post("/oauth2/token").with(httpBasic(CLIENT_ID, CLIENT_SECRET))
				.param("grant_type", "client_credentials")
				.param("scope", scope))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return "Bearer " + JsonPath.read(body, "$.access_token");
	}

}
