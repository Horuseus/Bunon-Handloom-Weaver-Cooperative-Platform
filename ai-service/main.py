import hmac
import os
import urllib.error
import urllib.request

from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, UploadFile

from embedding import Embedder
from service import analyse as run_analysis

MAX_BYTES = 10 * 1024 * 1024
ADMIN_KEY = os.getenv("BUNON_ADMIN_KEY", "bunon-admin-health-key")
SPRING_AUTH_CHECK_URL = os.getenv("BUNON_SPRING_URL", "http://localhost:8080").rstrip("/") + "/admin/auth-check"

app = FastAPI(title="Bunon AI similarity service")
embedder = Embedder()


def require_admin(
    x_admin_key: str | None = Header(default=None, alias="X-Admin-Key"),
    authorization: str | None = Header(default=None, alias="Authorization"),
) -> None:
    # 1. Internal server-to-server call from Spring Boot (SimilarityService)
    if x_admin_key and hmac.compare_digest(x_admin_key, ADMIN_KEY):
        return

    # 2. Direct browser/API access: require HTTP Basic Auth verified against Spring Boot's ADMIN check
    if not authorization or not authorization.startswith("Basic "):
        raise HTTPException(
            status_code=401,
            detail="Admin login required.",
            headers={"WWW-Authenticate": 'Basic realm="Bunon Admin Health"'},
        )

    req = urllib.request.Request(SPRING_AUTH_CHECK_URL, headers={"Authorization": authorization})
    try:
        with urllib.request.urlopen(req, timeout=3) as resp:
            if resp.status == 200:
                return
    except urllib.error.HTTPError as exc:
        if exc.code == 403:
            raise HTTPException(status_code=403, detail="Admin role required.") from exc
        raise HTTPException(
            status_code=401,
            detail="Invalid admin credentials.",
            headers={"WWW-Authenticate": 'Basic realm="Bunon Admin Health"'},
        ) from exc
    except Exception as exc:
        raise HTTPException(status_code=503, detail="Could not verify admin session with Bunon server.") from exc

    raise HTTPException(status_code=403, detail="Admin role required.")


@app.get("/health", dependencies=[Depends(require_admin)])
def health():
    return {"status": "ok", "model": embedder.name}


@app.post("/analyse")
async def analyse(image: UploadFile = File(...), candidates: str = Form("[]")):
    data = await image.read()
    if not data or len(data) > MAX_BYTES:
        raise HTTPException(status_code=400, detail="Send a picture of up to 10 MB.")
    try:
        return run_analysis(data, candidates, embedder)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
