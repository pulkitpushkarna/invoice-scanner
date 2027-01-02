# Invoice scanner

Upload an invoice as PDF, PNG or JPEG. The app reads it with a vision model, checks the result, and stores it in
MongoDB. By default the model runs in your local [Ollama](https://ollama.com) and invoices never leave your machine. On a
server, the app can use [Amazon Bedrock](#models) instead.

Company admins can also upload [bank statements](#bank-statements) from Axis Bank. Those are read without a model.

Spring Boot 4.2.1, Java 25, Maven (wrapper included), MongoDB 8.2.

## Run it

You need JDK 25, Docker, and Ollama running with the model:

```bash
ollama pull qwen3-vl:8b-instruct
```

Then, from this folder, create a `.env` file with a client secret. Skip this if `.env` already exists; it is not
committed to git.

```bash
(umask 077; printf 'INVOICE_CLIENT_ID=invoice-client\nINVOICE_CLIENT_SECRET=%s\n' "$(openssl rand -hex 32)" > .env)
```

Start MongoDB and the app:

```bash
docker compose up -d --wait
```

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw spring-boot:run
```

In another terminal, start the web app (needs Node.js 22 or later) and open http://localhost:5173:

```bash
cd web && npm install && npm run dev
```

Register your company there, sign in, and add the people who upload invoices.

To use the API from a script instead, get an access token and upload an invoice:

```bash
TOKEN=$(./token.sh)
```

```bash
curl -H "Authorization: Bearer $TOKEN" -F file=@samples/handwritten.jpg http://localhost:8080/api/invoices
```

## Models

| `INVOICE_MODEL_PROVIDER` | Reads invoices with | Meant for |
| --- | --- | --- |
| `ollama` (default) | `qwen3-vl:8b-instruct` on this machine | Development |
| `bedrock` | `qwen.qwen3-vl-235b-a22b` in Amazon Bedrock, region `ap-south-1` (Mumbai) | Other environments |

Any other value stops the app at startup. Each invoice is stored with the name of the model that read it.

With `bedrock`, the page images and text of every uploaded invoice are sent to AWS, and AWS charges for each invoice. Ollama
does not have to run. The app needs AWS credentials, which the AWS SDK finds itself:

- On AWS, give the server (EC2 instance, ECS task) an IAM role with the permission below. No key has to be stored.
- Elsewhere, use an AWS profile (`AWS_PROFILE`) or a Bedrock API key in the environment variable
  `AWS_BEARER_TOKEN_BEDROCK`. The SDK does not read `.env`, so set these as real environment variables, and never commit
  them.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "bedrock:InvokeModel",
      "Resource": "arn:aws:bedrock:ap-south-1::foundation-model/qwen.qwen3-vl-235b-a22b"
    }
  ]
}
```

To try it from this machine:

```bash
INVOICE_MODEL_PROVIDER=bedrock ./mvnw spring-boot:run
```

- **Bedrock has only been tested against a stand-in, not the real service.** Its model is much larger than the local one, and
  the accuracy figures below do not apply to it. Compare both on your own invoices before relying on it.
- Bedrock cannot force this model to follow the JSON schema, so the schema is part of the instructions. An answer that does
  not fit is stored as `FAILED`, like any other unusable answer.
- In a trial with the local model behind the stand-in, three samples gave the same values as Ollama except one: the scribbled-out
  total of the smudged sample was filled in instead of left empty. Check unclear invoices with particular care.
- Bedrock accepts at most 20 images in a request, so keep `INVOICE_MAX_PAGES` at 20 or less. Images over 3.75 MB are sent as
  JPEG.

## Companies and users

| Role | Can do |
| --- | --- |
| Admin: whoever registered the company | Everything below, add and delete uploaders, delete invoices, and upload, see and delete bank statements |
| Uploader | Upload invoices and see all invoices of their company |

- A company only ever sees its own users and invoices.
- Deleting an invoice is permanent. A copy that was flagged as its duplicate stays flagged.
- Deleting a user takes effect at once, even if they are signed in. Their invoices stay with the company.
- An email address can belong to one company only. The admin cannot be deleted.
- The admin chooses an uploader's first password. Passwords cannot be changed or reset yet, and emails are not verified.
- Anyone who can open the web app can register a company.

The web app is in `web/`: React, TanStack Router, TanStack Query and TanStack Table. It signs in with the authorization
code flow and PKCE as the public client `invoice-web`, and keeps its token in memory only. `npm run dev` passes API calls
to `http://127.0.0.1:8080`; set `BACKEND_URL` to change that. There is no production setup yet: that needs a web server
that serves `web/dist` and passes `/api`, `/oauth2`, `/logout`, `/login/csrf` and `POST /login` to the backend, with the
`Host` header unchanged.

## Access tokens

The app is its own OAuth2 authorization server. Every API call needs a token in the `Authorization: Bearer` header.
The web app gets its own. For scripts, `token.sh` gets one; any other client sends its id and secret with HTTP Basic:

```
POST /oauth2/token
grant_type=client_credentials&scope=invoices:read invoices:write
```

| Scope | Allows |
| --- | --- |
| `invoices:read` | `GET` requests |
| `invoices:write` | Uploading invoices, and deleting them for admins; the script client cannot delete |
| `users:manage` | Managing users; web app only, and only for admins |

- A token lasts one hour. Tokens cannot be renewed or revoked; ask for a new one.
- The signing key is created at every start, so a restart makes earlier tokens invalid. Running several copies of the
  app would need a shared key.
- **The script client sees the invoices of every company**, so keep its secret to yourself. What it uploads belongs to no
  company and does not show up in the web app.

## API

| Request | Result |
| --- | --- |
| `POST /api/invoices` (multipart field `file`, optional `uploadId`) | Reads and stores one invoice. Send a random UUID as `uploadId` to follow its progress. Answers when done, about 10 to 35 s per invoice. |
| `POST /api/registrations` (JSON: `companyName`, `name`, `email`, `password`) | Registers a company and its admin. Needs no token. |
| `GET /api/me` | The signed-in user and their company |
| `GET /api/users`, `POST /api/users` (JSON: `name`, `email`, `password`), `DELETE /api/users/{id}` | The company's users; admins only |
| `GET /api/invoices/progress/{uploadId}` | The `stage` of an upload that is being handled: `PREPARING`, `READING` or `CHECKING`, otherwise null |
| `GET /api/invoices/{id}` | One invoice |
| `PUT /api/invoices/{id}/details` (JSON: `vendorGstin`, `customerGstin`, `cgst`, `sgst`, `igst`) | Enters values that the invoice does not show; null leaves one blank. For users, not for the script client |
| `DELETE /api/invoices/{id}` | Deletes one of the company's invoices; admins only |
| `GET /api/invoices/tally/gstins` | The GSTINs on the company's invoices, the most frequent first; admins only |
| `GET /api/invoices/tally/check?kind=PURCHASES&gstin=...` | What an export to Tally would contain and leave out; admins only. `kind` is `PURCHASES` or `SALES`. Optional: `id`, `from`, `to`, `includeReview` |
| `GET /api/invoices/tally?...&file=LEDGERS&account=...&cgst=...&sgst=...&igst=...&roundOff=...` | The file, with the parameters above, the names of the ledgers in Tally, and `file` and `format` as for statements |
| `GET /api/invoices?status=NEEDS_REVIEW&page=0&size=20` | A page of invoices, newest first. `status` is optional. |
| `POST /api/statements` (multipart field `file`) | Reads and stores one bank statement. This and the requests below are for admins only, not for the script client. |
| `GET /api/statements`, `GET /api/statements/{id}`, `DELETE /api/statements/{id}` | The company's bank statements |
| `GET /api/statements/{id}/transactions?page=0&size=50` | Its transactions, in the order of the statement |
| `GET /api/statements/{id}/tally?file=LEDGERS&bankLedger=...&suspenseLedger=...&byName=true` | A file for TallyPrime; `file` is `LEDGERS` or `VOUCHERS`, `format` is `XML` (default), `XLSX` or `JSON`, `from` and `to` are optional |
| `PUT /api/statements/{id}/transactions/{transactionId}/party` (JSON `{"name": "..."}`) | Enters a name where the bank printed none; an empty name removes it |

`status` is one of:

- `COMPLETED`: every expected field was read and the amounts add up. **It does not prove that names, numbers and
  dates were read correctly**; see [Accuracy](#accuracy).
- `NEEDS_REVIEW`: something is missing or inconsistent. `reviewReasons` says what: a missing field (including
  the customer's GSTIN on Indian invoices, except cash sales), amounts that do
  not add up, a GSTIN whose check digit is wrong, a date like 03/04/2026 that could be
  day or month first (Indian invoices are read as day first), or a due date before the invoice date.
  An invoice that the company uploaded before is flagged as a possible duplicate: same number, same vendor (GSTIN, or
  name when a GSTIN is missing or misread) and same April to March financial year. It is still stored. Uploads with
  the machine client are not compared.
  It is also flagged when tax is not split into CGST and SGST or IGST, or when these do not equal the tax.
  GSTINs and GST amounts that the invoice does not show stay null. A person can enter them, and `enteredFields` then
  names them. Values that were read cannot be changed.
- `FAILED`: the model could not be reached or gave no usable answer. `error` says why. Upload the file again to retry.

`sourceType` is `DIGITAL`, `SCANNED` or `HANDWRITTEN`. The model decides between the last two.

Errors use the standard problem format (`application/problem+json`) with an explanation in `detail`:

| Status | Meaning |
| --- | --- |
| 400, 413, 415, 422 | No file or an empty one, too large, not a PDF/PNG/JPEG, or damaged, locked or too many pages |
| 401 | The token is missing, expired or not valid |
| 403 | The token lacks the scope, or there is no such endpoint |
| 502 | Ollama rejected the request, or the model's answer was cut off or not valid |
| 503 | Ollama is not running, the model is not installed, or MongoDB is unavailable |
| 504 | Ollama took longer than `OLLAMA_TIMEOUT` |

## What it extracts

In `data`: vendor and customer name, address and GSTIN, invoice number, invoice and due date, currency, line items,
subtotal (the taxable amount), tax and its parts `cgst`, `sgst` and `igst`, round-off and total. The customer is the "Billed to" party.

Each line item has description, quantity, unit price (rate), discount percent, the amount as printed, and
`taxableAmount`. When the printed amount includes tax, the app works out `taxableAmount` as quantity x rate less
discount, and only if the lines then add up to the invoice's taxable total. Otherwise it is null.

## How it reads a file

1. The type is recognised from the file's content, not its name.
2. Every PDF page is sent as an image. If it has a real text layer, that text is sent too: the text gives exact
   characters and the image shows the columns. A page that is mostly one large image counts as a scan even if scanner software added its own text behind it.
3. Photos are turned upright, using EXIF data or the direction of the text lines, and shrunk to
   `INVOICE_MAX_IMAGE_EDGE`. Sideways pages inside a scanned PDF are not turned.
4. All pages go to the model in one request, with the answer constrained to
   [a JSON schema](src/main/resources/extraction/schema.json). The [prompt](src/main/resources/extraction/prompt.txt)
   tells the model to return null instead of guessing.
5. The answer is validated and checked, then saved in the `invoices` collection. Money is stored as `Decimal128`, dates
   as `YYYY-MM-DD` text. MongoDB documents leave out null fields; the API shows them.
6. A photo that would be flagged for review is read again at a larger size, and a sideways one also turned the other way.
   The reading with the fewest problems is kept, unless it fills in an amount that was unreadable at first. This makes
   flagged photos take about three times as long.

If the left edge of "Billed to" is hidden, for example by a page curl, the customer is completed from "Shipped to", but
only when the names and GSTINs show that it is the same party.

The uploaded file itself is not kept.

## Bank statements

Only the PDF that Axis Bank provides for download can be read, not a scan, a photo or another bank's statement. The app
takes the text from its columns, so nothing is guessed and Ollama does not have to run.

- Every transaction is checked against the running balance, and the sums against the totals and closing balance that the
  bank printed. `reviewReasons` lists what does not agree; it is empty when everything does.
- `type`, `reference` and `party` come from the bank's description, and are null when it does not contain them. The bank
  cuts long names short. A space is lost where a name happens to end exactly at the edge of the column.
- Where the bank printed no name, an admin can enter one on the page of the statement. It is stored as `enteredParty`, and
  `party` stays null. Uploading the statement again keeps it; it is deleted together with the transaction.
- Statements are in the `bankStatements` collection and transactions in `bankTransactions`. A transaction that is in
  several statements is stored once, and stays until the last of them is deleted.
- Of the account number, only the last four digits are stored as such. Descriptions are stored as printed, and can
  contain account numbers. The PAN, address and contact details in the statement are not stored, and neither is the file.

### Export to Tally

**Export to Tally** on the page of a statement gives two files for TallyPrime, as XML, Excel or JSON. Import the ledgers first
(Alt+O > Masters, existing masters: ignore duplicates), then the transactions (Alt+O > Transactions).

- XML works with every release, Excel with releases after 3.0.1, and JSON from 7.0. Older releases import XML only.
- The Excel files have the worksheets and columns of Tally's own sample files: choose "Default Template" when importing.
  Names can be corrected in Excel first, in both files. A voucher takes two or more rows, and only the first has a date.
  Do not change the column names, not even the space at the end of `Ledger Amount `: Tally then imports nothing and says
  that the file "did not match the Import settings".
- Money out becomes a Payment voucher and money in a Receipt voucher. The bank's description and the cheque number go into
  the narration. Transfers between own accounts are not recognised; change them to Contra in Tally.
- The bank ledger must exist in Tally. Other ledgers are created in the group `Suspense A/c`, to be moved to the right group
  there. A ledger that already has the same name in Tally is used as it is.
- Names that differ only in case, spaces and punctuation get one ledger. Names that the bank cut short or abbreviated do not.
- Tally adds every voucher again when a file is imported twice. For statements that overlap, choose the dates to export.
- **The files follow Tally's documented format, but have not been tried in Tally itself.** Use a copy of the company first.

**Invoices** are exported from the list of invoices, or one at a time from the page of an invoice.

- The company's own GSTIN decides: as the buyer on the invoice it is a Purchase, as the seller a Sale. Purchases and sales
  are exported separately, as they use other ledgers.
- Tax goes to CGST, SGST and IGST with the amounts on the invoice, or those entered on its page. They are never calculated.
- The form suggests the GSTIN with the name of the company, or else the one on most invoices.
- The ledgers for purchases, sales, tax and round-off must exist in Tally, as their GST settings are made there. Only
  ledgers for customers (`Sundry Debtors`) and suppliers (`Sundry Creditors`) are created.
- The invoice number becomes the number of a sale and the reference of a purchase.
- Left out, with the reason: invoices that need review unless chosen, amounts that do not add up, missing values, other
  currencies and second uploads of the same invoice. Invoices read before CGST, SGST and IGST were extracted do not have
  them: enter them, or delete and upload the invoice again.
- Items, tax rates and HSN codes are not exported. **The entries are for the accounts, and not enough for a GST return.**

On one real statement of 9 pages, the dates and amounts of all 235 transactions agreed with the bank's balances and
totals.

## Settings

Set these as environment variables or in `.env`:

| Variable | Default |
| --- | --- |
| `INVOICE_CLIENT_ID` | `invoice-client` |
| `INVOICE_CLIENT_SECRET` | none; required, at least 32 characters |
| `INVOICE_TOKEN_LIFETIME` | `1h` |
| `INVOICE_WEB_URL` | `http://localhost:5173`; where the web app runs |
| `MONGODB_URI` | `mongodb://localhost:27018/invoices?serverSelectionTimeoutMS=5000` |
| `INVOICE_MODEL_PROVIDER` | `ollama`; or `bedrock`, see [Models](#models) |
| `BEDROCK_REGION` | `ap-south-1` |
| `BEDROCK_MODEL` | `qwen.qwen3-vl-235b-a22b` |
| `BEDROCK_TIMEOUT` | `3m`, including retries |
| `BEDROCK_MAX_OUTPUT_TOKENS` | `8192`; the most this model allows |
| `OLLAMA_BASE_URL` | `http://localhost:11434` |
| `OLLAMA_MODEL` | `qwen3-vl:8b-instruct` |
| `OLLAMA_TIMEOUT` | `5m` |
| `OLLAMA_CONTEXT_LENGTH` | `32768` |
| `OLLAMA_MAX_OUTPUT_TOKENS` | `8192` |
| `INVOICE_MAX_FILE_SIZE` | `20MB` |
| `INVOICE_MAX_PAGES` | `10`; for invoices |
| `INVOICE_MAX_IMAGE_EDGE` | `1800` (pixels) |
| `SERVER_ADDRESS` | `127.0.0.1` |
| `SERVER_PORT` | `8080` |

The app and the Docker database accept connections from this machine only. Before changing `SERVER_ADDRESS`, put the app
behind HTTPS, because secrets and tokens would otherwise cross the network unencrypted. The database has no password.

## Accuracy

Measured on 22 December 2026 with `qwen3-vl:8b-instruct` on the invented invoices in `samples/`:

These figures leave out the address, GSTIN, discount and taxable amount fields.

| Sample | Values correct | Time |
| --- | --- | --- |
| `digital.pdf`, 2 pages | 29 of 29 | 18 s |
| `scanned.pdf`, 2 pages, German number format | 25 of 25 | 16 s |
| `handwritten.jpg` | 21 of 21 | 12 s |
| `handwritten-cursive.jpg` | 21 of 21 | 12 s |
| `handwritten-smudged.jpg` | 16 of 17 ("care" for "Care") | 32 s (read twice) |

In the smudged sample the invoice number and total are scribbled out. Both came back as null and the invoice was
flagged for review.

**Expect worse results on real handwriting.** These samples use handwriting fonts with random jitter, which are far more
regular than a person's writing, and five invoices are too few to give an error rate. The checks compare amounts with each other, so they cannot catch a misread name, number or date. Try your
own invoices, and have a person check handwritten ones until you trust the results.

On 39 real, printed GST invoices (33 phone photos and 6 PDFs, not included here), 509 of 515 values were right and 33
invoices were fully right. Photos took 15 s on average and PDFs 29 s. Three were flagged for review. Four were stored as
`COMPLETED` with a small text difference: three in an address and one in an item name. The app was adjusted using these
same invoices, so expect somewhat worse results on new ones.

On 2 January 2027 the same 39 files were read again with the prompt that also asks for CGST, SGST and IGST. In all 39 the
amounts add up to the tax, and the kind of GST agrees with the states in the GSTINs or, where it did not, with the photo:
two invoices really print IGST for a sale within Delhi. Of the other values one got worse, a seller's GSTIN on a photo
that is flagged for review, and one invoice number was found that was missing before.

Other models, on the cursive and smudged samples: `qwen3-vl:8b` took 30 to 46 s and `qwen3-vl:32b` 86 s each. Both missed
the subtotal on the smudged one, which `8b-instruct` read.

To measure again with the app running:

```bash
python3 samples/check.py
```

`SampleInvoiceGenerator`, in the test sources, draws the samples. It needs the macOS handwriting fonts.

## Tests

Docker must be running, because the API tests start a temporary MongoDB. Ollama and Bedrock are
replaced by stubs.

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw verify
```

## Known limits

- Whole-invoice discounts and shipping have no field of their own, so those invoices are flagged when the amounts do not add up.
- JPEG 2000 images inside PDFs are not decoded. Such pages look blank to the model.
- Uploading the same invoice twice stores it twice.
