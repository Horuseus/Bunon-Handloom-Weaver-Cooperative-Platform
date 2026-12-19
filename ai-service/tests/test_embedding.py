import io
import json
import os
import sys

import numpy as np
import pytest
from PIL import Image, ImageDraw, ImageEnhance, ImageOps

sys.path.insert(0, os.path.dirname(os.path.dirname(__file__)))

from embedding import CLASSIC_MODEL, Embedder, classic_embedding, load_image, similarity_percent  # noqa: E402
from service import analyse  # noqa: E402


def motif(seed: int, size: int = 256) -> Image.Image:
    rng = np.random.default_rng(seed)
    image = Image.new("RGB", (size, size), tuple(int(v) for v in rng.integers(0, 255, 3)))
    draw = ImageDraw.Draw(image)
    for _ in range(14):
        x0, y0 = rng.integers(0, size - 40, 2)
        x1, y1 = x0 + rng.integers(20, 120), y0 + rng.integers(20, 120)
        colour = tuple(int(v) for v in rng.integers(0, 255, 3))
        if rng.random() < 0.5:
            draw.rectangle([x0, y0, x1, y1], fill=colour)
        else:
            draw.ellipse([x0, y0, x1, y1], fill=colour)
    return image


def png(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


@pytest.fixture(scope="module")
def embedder():
    return Embedder("classic")


def test_identical_picture_scores_100():
    a = classic_embedding(motif(1))
    assert similarity_percent(a, a) == 100.0


def test_resized_copy_stays_very_close():
    original = motif(2)
    smaller = original.resize((120, 120))
    assert similarity_percent(classic_embedding(original), classic_embedding(smaller)) > 95


def test_recompressed_copy_stays_very_close():
    original = motif(3)
    buffer = io.BytesIO()
    original.save(buffer, format="JPEG", quality=60)
    copy = Image.open(io.BytesIO(buffer.getvalue())).convert("RGB")
    assert similarity_percent(classic_embedding(original), classic_embedding(copy)) > 95


def test_different_pictures_score_lower_than_copies():
    a, b = motif(4), motif(5)
    different = similarity_percent(classic_embedding(a), classic_embedding(b))
    copy = similarity_percent(classic_embedding(a), classic_embedding(a.resize((100, 100))))
    assert different < copy


def test_cropped_and_modified_copies_score_above_threshold(embedder):
    original = motif(8)
    w, h = original.size
    registered = analyse(png(original), "[]", embedder)
    candidates = json.dumps([{"id": 1, "model": registered["model"], "embedding": registered["embedding"]}])

    variants = [
        original.crop((int(w * 0.10), int(h * 0.10), int(w * 0.90), int(h * 0.90))),
        original.crop((0, 0, int(w * 0.75), int(h * 0.75))),
        ImageOps.mirror(original),
        original.rotate(90, expand=True),
        ImageEnhance.Brightness(original).enhance(1.2),
    ]
    for variant in variants:
        result = analyse(png(variant), candidates, embedder)
        assert result["scores"][0]["percent"] >= 85.0


def test_shape_mismatch_and_zero_vectors_score_zero():
    assert similarity_percent(np.ones(3), np.ones(4)) == 0.0
    assert similarity_percent(np.zeros(4), np.ones(4)) == 0.0


def test_load_image_rejects_garbage_and_flattens_transparency():
    with pytest.raises(ValueError):
        load_image(b"not a picture")
    rgba = Image.new("RGBA", (8, 8), (255, 0, 0, 0))
    assert load_image(png(rgba)).getpixel((0, 0)) == (255, 255, 255)


def test_analyse_scores_only_candidates_from_the_same_model(embedder):
    original = motif(6)
    first = analyse(png(original), "[]", embedder)
    candidates = [
        {"id": 1, "model": first["model"], "embedding": first["embedding"]},
        {"id": 2, "model": "resnet18-mv1", "embedding": [[0.1, 0.2]]},
        {"id": 3, "model": first["model"]},
        {"id": 4, "model": first["model"], "embedding": [[1.0, 2.0]]},
    ]
    result = analyse(png(original), json.dumps(candidates), embedder)
    assert result["model"] == CLASSIC_MODEL
    assert len(result["embedding"]) == 7
    by_id = {s["id"]: s["percent"] for s in result["scores"]}
    assert by_id[1] == pytest.approx(100.0, abs=0.05)
    assert by_id[4] == 0.0
    assert 2 not in by_id and 3 not in by_id


def test_analyse_rejects_bad_input(embedder):
    with pytest.raises(ValueError):
        analyse(png(motif(7)), "{not json", embedder)
    with pytest.raises(ValueError):
        analyse(png(motif(7)), '{"a": 1}', embedder)
    with pytest.raises(ValueError):
        analyse(b"junk", "[]", embedder)


def test_health_requires_admin():
    from fastapi.testclient import TestClient
    import main as ai_main

    client = TestClient(ai_main.app)
    assert client.get("/health").status_code == 401
    assert client.get("/health", headers={"X-Admin-Key": "wrong-key"}).status_code == 401

    ok = client.get("/health", headers={"X-Admin-Key": ai_main.ADMIN_KEY})
    assert ok.status_code == 200
    assert ok.json()["status"] == "ok"
