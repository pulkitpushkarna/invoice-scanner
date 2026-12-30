package com.invoicescanner.extraction;

import com.invoicescanner.invoice.InvoiceData;

/**
 * {@code customerUncertain} is true if the "Billed to" and "Shipped to" boxes disagree on the name, and
 * {@code vendorGstinUncertain} if the vendor's GSTIN was dropped because it was the customer's.
 */
public record Extraction(InvoiceData data, boolean handwritten, boolean customerUncertain,
		boolean vendorGstinUncertain) {
}
