from fastapi import FastAPI
from pydantic import BaseModel, Field

from conversation import handle_message

app = FastAPI(
    title="FreshPlate",
    version="1.0.0"
)


class MessageRequest(BaseModel):

    sender: str = Field(
        min_length=1,
        max_length=100
    )

    text: str = Field(
        default="",
        max_length=1000
    )


@app.get("/health")
def health():

    return {
        "status": "ok",
        "service": "FreshPlate",
        "inference_target": "Android",
        "runtime": "ExecuTorch",
    }


@app.post("/message")
def message(request: MessageRequest):

    reply = handle_message(
        request.sender,
        request.text
    )

    return {
        "status": "ok",
        "reply": reply
    }
