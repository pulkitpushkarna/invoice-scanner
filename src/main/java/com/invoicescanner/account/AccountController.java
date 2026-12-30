package com.invoicescanner.account;

import java.time.Instant;
import java.util.List;

import com.invoicescanner.security.Caller;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Company registration and user management. The company always comes from the token, never from the request. */
@RestController
@RequestMapping("/api")
class AccountController {

	private final AccountService service;

	AccountController(AccountService service) {
		this.service = service;
	}

	record Registration(@NotBlank @Size(max = 200) String companyName, @NotBlank @Size(max = 100) String name,
			@NotBlank @Email @Size(max = 254) String email, @NotNull @Size(min = 12, max = 72) String password) {
	}

	record NewUser(@NotBlank @Size(max = 100) String name, @NotBlank @Email @Size(max = 254) String email,
			@NotNull @Size(min = 12, max = 72) String password) {
	}

	record UserView(String id, String name, String email, Role role, Instant createdAt) {

		static UserView of(User user) {
			return new UserView(user.id(), user.name(), user.email(), user.role(), user.createdAt());
		}

	}

	record Me(UserView user, String companyName) {
	}

	@PostMapping("/registrations")
	@ResponseStatus(HttpStatus.CREATED)
	UserView register(@Valid @RequestBody Registration request) {
		return UserView.of(service.register(request.companyName(), request.name(), request.email(), request.password()));
	}

	@GetMapping("/me")
	Me me(@AuthenticationPrincipal Caller caller) {
		return new Me(UserView.of(caller.user()), service.companyName(caller.user().companyId()));
	}

	@GetMapping("/users")
	List<UserView> users(@AuthenticationPrincipal Caller caller) {
		return service.usersOf(caller.user().companyId()).stream().map(UserView::of).toList();
	}

	@PostMapping("/users")
	@ResponseStatus(HttpStatus.CREATED)
	UserView add(@AuthenticationPrincipal Caller caller, @Valid @RequestBody NewUser request) {
		return UserView
			.of(service.addUploader(caller.user().companyId(), request.name(), request.email(), request.password()));
	}

	@DeleteMapping("/users/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Caller caller, @PathVariable String id) {
		service.deleteUploader(caller.user().companyId(), id);
	}

}
