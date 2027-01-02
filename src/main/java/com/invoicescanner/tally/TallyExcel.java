package com.invoicescanner.tally;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * The worksheets and column names of Tally's own sample files, so that its "Default Template" fits and
 * nobody has to map columns. Tally imports nothing at all when the columns are not as it expects.
 */
class TallyExcel implements TallyFormat.Writer {

	private record Column(String name, int width) {
	}

	@Override
	public byte[] ledgers(Collection<TallyLedger> ledgers) {
		List<Object[]> rows = new ArrayList<>();
		for (TallyLedger ledger : ledgers) {
			rows.add(new Object[] { ledger.name(), ledger.group() });
		}
		return write("Ledger", List.of(new Column("Name", 40), new Column("Group Name", 20)), rows);
	}

	/** A voucher takes one row for each ledger, and only the first has its date and numbers. */
	@Override
	public byte[] vouchers(List<TallyVoucher> vouchers) {
		// In the order of the sample. The space at the end of "Ledger Amount " is in the sample too.
		List<Column> columns = List.of(new Column("Voucher Date", 14), new Column("Voucher Type Name", 20),
				new Column("Voucher Number", 18), new Column("Ledger Name", 40), new Column("Ledger Amount ", 18),
				new Column("Ledger Amount Dr/Cr", 22), new Column("Reference No.", 18),
				new Column("Reference Date", 16), new Column("Voucher Narration", 90));
		List<Object[]> rows = new ArrayList<>();
		for (TallyVoucher voucher : vouchers) {
			boolean first = true;
			for (TallyVoucher.Line line : voucher.lines()) {
				rows.add(new Object[] { first ? voucher.date() : null, first ? voucher.type() : null,
						first ? voucher.number() : null, line.ledger(), line.amount(), line.debit() ? "Dr" : "Cr",
						first ? voucher.reference() : null,
						first && voucher.reference() != null ? voucher.date() : null,
						first ? voucher.narration() : null });
				first = false;
			}
		}
		return write("Accounting Voucher", columns, rows);
	}

	/** Leaves out empty columns: Tally wants no "Voucher Number" column when vouchers have no number. */
	private static byte[] write(String name, List<Column> columns, List<Object[]> rows) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (XSSFWorkbook workbook = new XSSFWorkbook()) {
			Sheet sheet = workbook.createSheet(name);
			CellStyle bold = workbook.createCellStyle();
			Font font = workbook.createFont();
			font.setBold(true);
			bold.setFont(font);
			CellStyle date = style(workbook, "dd/mmm/yyyy");
			CellStyle amount = style(workbook, "#,##0.00");
			Row header = sheet.createRow(0);
			rows.forEach(row -> sheet.createRow(sheet.getLastRowNum() + 1));
			int index = 0;
			for (int i = 0; i < columns.size(); i++) {
				int source = i;
				if (rows.stream().allMatch(row -> row[source] == null)) {
					continue;
				}
				Cell title = header.createCell(index);
				title.setCellValue(columns.get(i).name());
				title.setCellStyle(bold);
				sheet.setColumnWidth(index, columns.get(i).width() * 256);
				for (int j = 0; j < rows.size(); j++) {
					Object value = rows.get(j)[i];
					if (value == null) {
						continue;
					}
					Cell cell = sheet.getRow(j + 1).createCell(index);
					switch (value) {
						case LocalDate day -> {
							cell.setCellValue(day);
							cell.setCellStyle(date);
						}
						case BigDecimal number -> {
							cell.setCellValue(number.doubleValue());
							cell.setCellStyle(amount);
						}
						default -> cell.setCellValue(value.toString());
					}
				}
				index++;
			}
			sheet.createFreezePane(0, 1);
			workbook.write(bytes);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return bytes.toByteArray();
	}

	private static CellStyle style(XSSFWorkbook workbook, String format) {
		CellStyle style = workbook.createCellStyle();
		style.setDataFormat(workbook.createDataFormat().getFormat(format));
		return style;
	}

}
