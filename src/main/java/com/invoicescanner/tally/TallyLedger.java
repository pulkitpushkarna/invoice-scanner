package com.invoicescanner.tally;

/** An account to create in Tally, in one of the groups that every Tally company has. */
public record TallyLedger(String name, String group) {

	public TallyLedger {
		name = TallyText.clean(name);
	}

}
