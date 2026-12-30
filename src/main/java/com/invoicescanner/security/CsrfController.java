package com.invoicescanner.security;

import java.util.Map;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Gives the web app the token that its sign-in and sign-out forms must send. */
@RestController
class CsrfController {

	@GetMapping("/login/csrf")
	Map<String, String> csrf(CsrfToken token) {
		return Map.of("parameterName", token.getParameterName(), "token", token.getToken());
	}

}
