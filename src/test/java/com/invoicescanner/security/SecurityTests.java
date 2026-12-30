package com.invoicescanner.security;

import java.time.Instant;

import com.invoicescanner.TestcontainersConfiguration;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = { "security.client-id=" + AccessTokens.CLIENT_ID })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SecurityTests {

	private static final MockMultipartFile FILE = new MockMultipartFile("file", "a.txt", null, "text".getBytes());

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JWKSource<SecurityContext> signingKey;

	@Test
	void rejectsRequestsWithoutAToken() throws Exception {
		mvc.perform(get("/api/invoices")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/invoices/1")).andExpect(status().isUnauthorized());
		mvc.perform(multipart("/api/invoices").file(FILE)).andExpect(status().isUnauthorized());
	}

	@Test
	void doesNotAcceptTheClientSecretInPlaceOfAToken() throws Exception {
		mvc.perform(get("/api/invoices").with(httpBasic(AccessTokens.CLIENT_ID, AccessTokens.CLIENT_SECRET)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void givesNoTokenForAWrongSecretOrAnUnknownScope() throws Exception {
		mvc.perform(post("/oauth2/token").with(httpBasic(AccessTokens.CLIENT_ID, "wrong"))
			.param("grant_type", "client_credentials")).andExpect(status().isUnauthorized());
		mvc.perform(post("/oauth2/token").with(httpBasic(AccessTokens.CLIENT_ID, AccessTokens.CLIENT_SECRET))
			.param("grant_type", "client_credentials")
			.param("scope", "admin")).andExpect(status().isBadRequest());
	}

	@Test
	void limitsATokenToItsScope() throws Exception {
		String read = AccessTokens.bearer(mvc, "invoices:read");
		mvc.perform(get("/api/invoices").header("Authorization", read)).andExpect(status().isOk());
		mvc.perform(multipart("/api/invoices").file(FILE).header("Authorization", read))
			.andExpect(status().isForbidden());

		String write = AccessTokens.bearer(mvc, "invoices:write");
		mvc.perform(get("/api/invoices").header("Authorization", write)).andExpect(status().isForbidden());
		// Allowed in, and then turned down for the file type.
		mvc.perform(multipart("/api/invoices").file(FILE).header("Authorization", write))
			.andExpect(status().isUnsupportedMediaType());
	}

	@Test
	void rejectsExpiredAndAlteredTokens() throws Exception {
		Instant now = Instant.now();
		String expired = new NimbusJwtEncoder(signingKey).encode(JwtEncoderParameters.from(JwtClaimsSet.builder()
			.issuedAt(now.minusSeconds(7200))
			.expiresAt(now.minusSeconds(3600))
			.claim("scope", "invoices:read")
			.build())).getTokenValue();
		mvc.perform(get("/api/invoices").header("Authorization", "Bearer " + expired))
			.andExpect(status().isUnauthorized());

		String[] parts = AccessTokens.bearer(mvc, "invoices:read").split("\\.");
		String altered = parts[0] + "." + parts[1] + "." + new StringBuilder(parts[2]).reverse();
		mvc.perform(get("/api/invoices").header("Authorization", altered)).andExpect(status().isUnauthorized());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api", "/api/actuator", "/api/anything", "/api/users", "/api/me" })
	void deniesTheMachineClientEverythingElse(String path) throws Exception {
		String token = AccessTokens.bearer(mvc, "invoices:read invoices:write");
		mvc.perform(get(path).header("Authorization", token)).andExpect(status().isForbidden());
		mvc.perform(delete("/api/invoices/1").header("Authorization", token)).andExpect(status().isForbidden());
	}

}
