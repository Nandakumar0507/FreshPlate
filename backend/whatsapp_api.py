import os
import tempfile
import secrets
from pathlib import Path
from io import BytesIO

from fastapi import (
    FastAPI,
    UploadFile,
    File,
    Form,
    Header,
    HTTPException
)
from pydantic import BaseModel, Field
from PIL import Image, ImageOps

from conversation import handle_message

app = FastAPI(
    title="FreshPlate WhatsApp API",
    version="1.0.0",
    docs_url=None,
    redoc_url=None,
    openapi_url=None
)

TOKEN = os.environ.get("FRESHPLATE_API_TOKEN", "")
MAX_IMAGE_BYTES = 10 * 1024 * 1024
Image.MAX_IMAGE_PIXELS = 20_000_000


def authenticate(token):
    if not TOKEN or not secrets.compare_digest(
        token or "", TOKEN
    ):
        raise HTTPException(
            status_code=401,
            detail="Unauthorized"
        )


class TextMessage(BaseModel):
    sender: str = Field(min_length=1, max_length=100)
    text: str = Field(default="", max_length=1000)


@app.get("/health")
def health():
    return {
        "status": "ok",
        "service": "FreshPlate",
        "transport": "Baileys",
        "inference_target": "Android",
        "runtime": "ExecuTorch"
    }


@app.post("/message")
def text_message(
    request: TextMessage,
    x_freshplate_token: str = Header(default="")
):
    authenticate(x_freshplate_token)

    try:
        reply = handle_message(
            request.sender,
            text=request.text
        )

        return {
            "status": "ok",
            "reply": reply
        }

    except Exception as error:
        print("Text processing error:", type(error).__name__)
        raise HTTPException(
            status_code=503,
            detail="Processing unavailable"
        )


@app.post("/image")
def image_message(
    sender: str = Form(...),
    text: str = Form(default=""),
    image: UploadFile = File(...),
    x_freshplate_token: str = Header(default="")
):
    authenticate(x_freshplate_token)

    if not 1 <= len(sender) <= 100:
        raise HTTPException(400, "Invalid sender")

    if len(text) > 1000:
        raise HTTPException(400, "Text too long")

    raw = image.file.read(MAX_IMAGE_BYTES + 1)

    if not raw or len(raw) > MAX_IMAGE_BYTES:
        raise HTTPException(413, "Invalid image size")

    with tempfile.TemporaryDirectory(
        prefix="freshplate-"
    ) as directory:

        path = Path(directory) / "food.jpg"

        try:
            with Image.open(BytesIO(raw)) as source:

                if source.format not in {
                    "JPEG", "PNG", "WEBP"
                }:
                    raise ValueError("Unsupported format")

                if source.width * source.height > 20_000_000:
                    raise ValueError("Image dimensions too large")

                source.load()

                converted = ImageOps.exif_transpose(
                    source
                ).convert("RGB")

                converted.thumbnail((1024, 1024))

                converted.save(
                    path,
                    format="JPEG",
                    quality=90
                )

        except Exception:
            raise HTTPException(400, "Invalid food image")

        try:
            reply = handle_message(
                sender,
                text=text,
                image=str(path)
            )

            return {
                "status": "ok",
                "reply": reply
            }

        except Exception as error:
            print(
                "Image processing error:",
                type(error).__name__
            )

            raise HTTPException(
                status_code=503,
                detail="Android processing unavailable"
            )
