package com.invoicescanner.account;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bson.types.ObjectId;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {

	/** BCrypt cannot use more. */
	private static final int MAX_PASSWORD_BYTES = 72;

	private final CompanyRepository companies;

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	AccountService(CompanyRepository companies, UserRepository users, PasswordEncoder passwordEncoder) {
		this.companies = companies;
		this.users = users;
		this.passwordEncoder = passwordEncoder;
	}

	/** Creates a company and its admin. */
	User register(String companyName, String name, String email, String password) {
		Company company = companies.insert(new Company(new ObjectId().toHexString(), companyName.strip(), Instant.now()));
		try {
			return addUser(company.id(), name, email, password, Role.ADMIN);
		}
		catch (RuntimeException ex) {
			companies.deleteById(company.id());
			throw ex;
		}
	}

	User addUploader(String companyId, String name, String email, String password) {
		return addUser(companyId, name, email, password, Role.UPLOADER);
	}

	private User addUser(String companyId, String name, String email, String password, Role role) {
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The password is too long");
		}
		try {
			return users.insert(new User(null, companyId, name.strip(), normalize(email), passwordEncoder.encode(password),
					role, Instant.now()));
		}
		catch (DuplicateKeyException ex) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "This email address already has an account");
		}
	}

	List<User> usersOf(String companyId) {
		return users.findByCompanyIdOrderByCreatedAt(companyId);
	}

	void deleteUploader(String companyId, String userId) {
		User user = users.findByIdAndCompanyId(userId, companyId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such user"));
		if (user.role() == Role.ADMIN) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "The company's admin cannot be deleted");
		}
		users.delete(user);
	}

	String companyName(String companyId) {
		return companies.findById(companyId).map(Company::name).orElseThrow();
	}

	public Optional<User> findUser(String id) {
		return users.findById(id);
	}

	public Optional<User> findUserByEmail(String email) {
		return users.findByEmail(normalize(email));
	}

	private static String normalize(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

}
