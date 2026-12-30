package com.invoicescanner.security;

import java.util.Collection;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class CallerAuthentication extends AbstractAuthenticationToken {

	private final Jwt token;

	private final Caller caller;

	CallerAuthentication(Jwt token, Caller caller, Collection<? extends GrantedAuthority> authorities) {
		super(authorities);
		this.token = token;
		this.caller = caller;
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return token;
	}

	@Override
	public Object getPrincipal() {
		return caller;
	}

	@Override
	public String getName() {
		return token.getSubject();
	}

}
