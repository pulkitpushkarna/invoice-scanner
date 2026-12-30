package com.invoicescanner.invoice;

/** What the server is doing with an upload, in order. */
enum ScanStage {
	/** Opening the file and turning its pages into images. */
	PREPARING,
	/** The model is reading the pages. */
	READING,
	/** Checking the values. A photo with problems is read again here, which takes a while. */
	CHECKING
}
