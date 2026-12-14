# Photo Bank protocol

Photo Bank listens on port `8788`.

`POST /upload`

Headers:

- `X-PhotoBank-Pin`: the bank PIN
- `X-PhotoBank-Name`: original file name
- `Content-Type`: image or video MIME type
- `Content-Length`: byte size

The body is the file. The bank reads exactly `Content-Length` bytes, or a chunked body if that header is absent. A matching PIN stores the file and returns `stored` plus the byte count. A short or interrupted upload is deleted instead of being left as a broken image.

While the bank is open it publishes a retained MQTT message on `photobank/<first 20 hex chars of SHA-256(pin)>` with JSON `{ "url": "https://….serveousercontent.com", "local": "http://…" }`. The public URL is a Serveo tunnel to the storage phone.

`GET /health` returns `ok`. Browser uploads from the web dash use the same `POST /upload`. The bank answers CORS preflight and sends `Access-Control-Allow-Origin: *`.
