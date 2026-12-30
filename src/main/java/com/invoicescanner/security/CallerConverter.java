package com.invoicescanner.security;

import java.util.ArrayList;
import java.util.List;

import com.invoicescanner.account.AccountService;
import com.invoicescanner.account.Role;
import com.invoicescanner.account.User;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.stereotype.Component;

/**
 * Looks up the user behind a token on every request, so that deleting a user takes effect at once and
 * not when the token expires.
 */
@Component
class CallerConverter implements Converter<Jwt, AbstractAuthenticationToken> {

	static final String USER_ID = "user_id";

	static final String COMPANY_USER = "COMPANY_USER";

	static final String COMPANY_ADMIN = "COMPANY_ADMIN";

	private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

	private final AccountService accounts;

	private final String machineClientId;

	CallerConverter(AccountService accounts, SecurityProperties properties) {
		this.accounts = accounts;
		this.machineClientId = properties.clientId();
	}

	@Override
	public AbstractAuthenticationToken convert(Jwt token) {
		List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(token));
		String userId = token.getClaimAsString(USER_ID);
		if (userId == null) {
			// Client credentials tokens carry the client id as the subject and as the audience.
			if (!machineClientId.equals(token.getSubject()) || !token.getAudience().contains(machineClientId)) {
				throw new InvalidBearerTokenException("The token does not belong to a user");
			}
			return new CallerAuthentication(token, new Caller(null), authorities);
		}
		User user = accounts.findUser(userId)
			.orElseThrow(() -> new InvalidBearerTokenException("The user no longer exists"));
		if (user.role() != Role.ADMIN) {
			authorities.removeIf(authority -> ("SCOPE_" + SecurityConfiguration.MANAGE_USERS).equals(authority.getAuthority()));
		}
		else if (authorities.contains(new SimpleGrantedAuthority("SCOPE_" + SecurityConfiguration.WRITE))) {
			authorities.add(new SimpleGrantedAuthority(COMPANY_ADMIN));
		}
		authorities.add(new SimpleGrantedAuthority(COMPANY_USER));
		return new CallerAuthentication(token, new Caller(user), authorities);
	}

}
