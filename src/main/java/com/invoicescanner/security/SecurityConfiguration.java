package com.invoicescanner.security;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.UUID;

import com.invoicescanner.account.AccountService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

/**
 * Makes the app its own OAuth2 authorization server and protects the API with the tokens it issues.
 * People sign in through the web app, a public client that uses the authorization code flow with PKCE.
 * Scripts swap a client id and secret for a token (client credentials).
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

	static final String READ = "invoices:read";

	static final String WRITE = "invoices:write";

	static final String MANAGE_USERS = "users:manage";

	static final String WEB_CLIENT_ID = "invoice-web";

	/** The token, key and metadata endpoints. */
	@Bean
	@Order(1)
	SecurityFilterChain authorizationServer(HttpSecurity http) throws Exception {
		return http
			.oauth2AuthorizationServer(server -> http.securityMatcher(server.getEndpointsMatcher()))
			.authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
			// Browsers are sent to the web app's sign-in page; other clients get a 401.
			.exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
					new LoginUrlAuthenticationEntryPoint("/login"), new MediaTypeRequestMatcher(MediaType.TEXT_HTML)))
			.build();
	}

	@Bean
	@Order(2)
	SecurityFilterChain api(HttpSecurity http, CallerConverter callers) throws Exception {
		return http
			.securityMatcher("/api/**")
			.authorizeHttpRequests(requests -> requests
				.requestMatchers("/api/invoices/tally/**").hasAuthority(CallerConverter.COMPANY_ADMIN)
				.requestMatchers(HttpMethod.GET, "/api/invoices/**").hasAuthority("SCOPE_" + READ)
				.requestMatchers(HttpMethod.POST, "/api/invoices/**").hasAuthority("SCOPE_" + WRITE)
				.requestMatchers(HttpMethod.PUT, "/api/invoices/*/details").hasAuthority(CallerConverter.COMPANY_USER)
				.requestMatchers(HttpMethod.DELETE, "/api/invoices/**").hasAuthority(CallerConverter.COMPANY_ADMIN)
				// Statements show every payment of the company, so uploaders and scripts do not get them.
				.requestMatchers("/api/statements/**").hasAuthority(CallerConverter.COMPANY_ADMIN)
				.requestMatchers(HttpMethod.POST, "/api/registrations").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/me").hasAuthority(CallerConverter.COMPANY_USER)
				.requestMatchers("/api/users/**").hasAuthority("SCOPE_" + MANAGE_USERS)
				.anyRequest().denyAll())
			.oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(callers)))
			// Each call would otherwise change the id of the browser's session, and calls sent at the same
			// time would leave it with an outdated id and sign the user out.
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
				.sessionFixation(fixation -> fixation.none()))
			// Tokens are sent in a header, never by the browser on its own, so CSRF does not apply.
			.csrf(AbstractHttpConfigurer::disable)
			.build();
	}

	/** Sign-in and sign-out. The web app shows the page at /login; only its form is sent here. */
	@Bean
	@Order(3)
	SecurityFilterChain signIn(HttpSecurity http) throws Exception {
		return http
			.authorizeHttpRequests(requests -> requests
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.GET, "/login/csrf").permitAll()
				.anyRequest().denyAll())
			.formLogin(form -> form.loginPage("/login").permitAll())
			.logout(logout -> logout.logoutSuccessUrl("/login?signedOut"))
			// Reached when the form was open for so long that its session ended.
			.exceptionHandling(errors -> errors
				.accessDeniedHandler((request, response, ex) -> response.sendRedirect("/login?expired")))
			.build();
	}

	@Bean
	UserDetailsService userDetailsService(AccountService accounts) {
		return email -> accounts.findUserByEmail(email)
			.map(SignedInUser::new)
			.orElseThrow(() -> new UsernameNotFoundException("No such user"));
	}

	/** Puts the user's id in the token, and gives no token to a user deleted since signing in. */
	@Bean
	OAuth2TokenCustomizer<JwtEncodingContext> userIdClaim(AccountService accounts) {
		return context -> {
			if (context.getPrincipal().getPrincipal() instanceof SignedInUser user) {
				if (accounts.findUser(user.id()).isEmpty()) {
					throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
				}
				context.getClaims().claim(CallerConverter.USER_ID, user.id());
			}
		};
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	@Bean
	RegisteredClientRepository clients(SecurityProperties properties, PasswordEncoder encoder) {
		TokenSettings tokens = TokenSettings.builder().accessTokenTimeToLive(properties.tokenLifetime()).build();
		RegisteredClient web = RegisteredClient.withId(WEB_CLIENT_ID)
			.clientId(WEB_CLIENT_ID)
			.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
			.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
			.redirectUri(properties.webUrl() + "/callback")
			.scope(READ)
			.scope(WRITE)
			.scope(MANAGE_USERS)
			.clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(false).build())
			.tokenSettings(tokens)
			.build();
		RegisteredClient machine = RegisteredClient.withId(properties.clientId())
			.clientId(properties.clientId())
			.clientSecret(encoder.encode(properties.clientSecret()))
			.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
			.authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
			.scope(READ)
			.scope(WRITE)
			.tokenSettings(tokens)
			.build();
		return new InMemoryRegisteredClientRepository(web, machine);
	}

	/** A new signing key at every start, so a restart makes earlier tokens invalid. */
	@Bean
	JWKSource<SecurityContext> signingKey() throws NoSuchAlgorithmException {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		KeyPair pair = generator.generateKeyPair();
		RSAKey key = new RSAKey.Builder((RSAPublicKey) pair.getPublic()).privateKey(pair.getPrivate())
			.keyID(UUID.randomUUID().toString())
			.build();
		return new ImmutableJWKSet<>(new JWKSet(key));
	}

	@Bean
	JwtDecoder jwtDecoder(JWKSource<SecurityContext> signingKey) {
		return OAuth2AuthorizationServerConfiguration.jwtDecoder(signingKey);
	}

}
