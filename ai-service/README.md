# Bunon AI similarity service (F2)

A small FastAPI service that turns a design picture into multi-view embeddings (full image plus overlapping crops)
and scores uploads against registered designs in Bunon, catching cropped, flipped, rotated, and slightly edited copies.
If the service is off, Bunon falls back to its built-in multi-crop picture check, so nothing breaks.

## Run

```bash
cd ai-service
python -m venv .venv
.venv\Scripts\activate          # Windows   (Mac/Linux: source .venv/bin/activate)
pip install -r requirements.txt
uvicorn main:app --port 8000
```

Open http://localhost:8000/health and sign in with a Bunon **Administrator** account (e.g. `admin@bunon.test` / `bunon123`).
FastAPI verifies Basic Auth credentials against Spring Boot's admin-only `/admin/auth-check` endpoint (or accepts the shared `X-Admin-Key` header from Spring Boot).

For the pretrained ResNet-18 model (`resnet18-mv1`), also run `pip install torch torchvision` (the first start downloads the weights).
Without them the service uses the built-in multi-view embedding (`classic-v2`). Set `BUNON_EMBEDDER=classic` to force it.

## API

| Method | Path | Access | Purpose |
| --- | --- | --- | --- |
| GET | `/health` | Admin only (`Basic` or `X-Admin-Key`) | `{status, model}` |
| POST | `/analyse` | Internal (Spring Boot) | multipart: `image` and `candidates` JSON list |

## Settings in Bunon (`application.properties`)

- `bunon.similarity.enabled` (true/false)
- `bunon.similarity.url` (default `http://localhost:8000`)
- `bunon.similarity.threshold` (default 80)
- `bunon.similarity.admin-key` (must match `BUNON_ADMIN_KEY` env var if customized)

## Tests

```bash
python -m pytest tests
```
