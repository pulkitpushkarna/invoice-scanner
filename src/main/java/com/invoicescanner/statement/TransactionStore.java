package com.invoicescanner.statement;

import java.util.List;
import java.util.Optional;

import org.bson.Document;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.BulkOperations.BulkMode;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Keeps each transaction once, with the ids of all statements that contain it. */
@Component
class TransactionStore implements ApplicationRunner {

	private static final Sort ORDER = Sort.by("date", "dayOrder");

	private final MongoTemplate mongo;

	TransactionStore(MongoTemplate mongo) {
		this.mongo = mongo;
	}

	@Override
	public void run(ApplicationArguments args) {
		mongo.indexOps(BankTransaction.class)
			.createIndex(new Index("companyId", Direction.ASC).on("statementIds", Direction.ASC)
				.on("date", Direction.ASC)
				.on("dayOrder", Direction.ASC));
	}

	/** Adds the transactions to the statement, and returns how many were not known yet. */
	int add(String statementId, List<BankTransaction> transactions) {
		if (transactions.isEmpty()) {
			return 0;
		}
		BulkOperations bulk = mongo.bulkOps(BulkMode.UNORDERED, BankTransaction.class);
		for (BankTransaction transaction : transactions) {
			Document fields = new Document();
			mongo.getConverter().write(transaction, fields);
			fields.remove("_id");
			fields.remove("statementIds");
			Update update = new Update().addToSet("statementIds", statementId);
			fields.forEach(update::setOnInsert);
			bulk.upsert(Query.query(Criteria.where("_id").is(transaction.id())), update);
		}
		return bulk.execute().getUpserts().size();
	}

	/** Deletes the statement's transactions, except those that another statement contains too. */
	void remove(String companyId, String statementId) {
		mongo.updateMulti(inStatement(companyId, statementId), new Update().pull("statementIds", statementId),
				BankTransaction.class);
		mongo.remove(Query.query(Criteria.where("companyId").is(companyId).and("statementIds").size(0)),
				BankTransaction.class);
	}

	Page<BankTransaction> find(String companyId, String statementId, Pageable pageable) {
		Query query = inStatement(companyId, statementId);
		long total = mongo.count(query, BankTransaction.class);
		return new PageImpl<>(mongo.find(query.with(pageable).with(ORDER), BankTransaction.class), pageable, total);
	}

	List<BankTransaction> findAll(String companyId, String statementId) {
		return mongo.find(inStatement(companyId, statementId).with(ORDER), BankTransaction.class);
	}

	/**
	 * Sets the name of a transaction for which the bank printed none, or removes it when it is null.
	 * Any other transaction is returned unchanged.
	 */
	Optional<BankTransaction> enterParty(String companyId, String statementId, String id, String name) {
		Update update = name == null ? new Update().unset("enteredParty") : new Update().set("enteredParty", name);
		mongo.updateFirst(transaction(companyId, statementId, id).addCriteria(Criteria.where("party").isNull()),
				update, BankTransaction.class);
		return Optional
			.ofNullable(mongo.findOne(transaction(companyId, statementId, id), BankTransaction.class));
	}

	private static Query transaction(String companyId, String statementId, String id) {
		return inStatement(companyId, statementId).addCriteria(Criteria.where("_id").is(id));
	}

	private static Query inStatement(String companyId, String statementId) {
		return Query.query(Criteria.where("companyId").is(companyId).and("statementIds").is(statementId));
	}

}
