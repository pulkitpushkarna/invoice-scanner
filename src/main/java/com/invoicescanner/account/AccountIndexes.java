package com.invoicescanner.account;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/** Only the database can guarantee unique emails, so the app does not start without this index. */
@Component
class AccountIndexes implements ApplicationRunner {

	private final MongoTemplate mongo;

	AccountIndexes(MongoTemplate mongo) {
		this.mongo = mongo;
	}

	@Override
	public void run(ApplicationArguments args) {
		mongo.indexOps(User.class).createIndex(new Index("email", Direction.ASC).unique());
		mongo.indexOps(User.class).createIndex(new Index("companyId", Direction.ASC));
	}

}
