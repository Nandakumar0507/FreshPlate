import json
import sys
import time
from pathlib import Path

ROOT = Path.home() / "freshplate-whatsapp"

sys.path.insert(0, str(ROOT / "backend"))

from conversation import handle_message, SESSIONS

sender = "freshplate-local-test"

images = sorted(
    (
        Path.home()
        / "freshplate-device-benchmark"
        / "android_test_images"
        / "pizza"
    ).glob("*.jpg")
)

if not images:
    raise SystemExit("Pizza test image not found.")

image = images[0]

tests = [
    ("WELCOME", "START", None),
    ("IMAGE RECOGNITION", "", image),
    ("FOOD CONFIRMATION", "YES", None),
    ("FOLLOW-UP QUESTION",
     "Why is protein important in this meal?", None),
    ("MEAL STATUS", "STATUS", None),
    ("RESET", "RESET", None),
    ("DIRECT FOOD ASSESSMENT",
     "NUTRITION chicken biryani", None),
    ("UNSUPPORTED FOOD",
     "NUTRITION unknown_test_food", None),
    ("FOOD CORRECTION", "pizza", None),
    ("FINAL RESET", "RESET", None),
]

results = []

for name, text, image_path in tests:

    print(f"\n========== {name} ==========", flush=True)

    started = time.monotonic()

    try:

        reply = handle_message(
            sender,
            text=text,
            image=image_path
        )

        session = SESSIONS[sender]

        if name == "IMAGE RECOGNITION":
            assert session["pending_food"] == "pizza"

        elif name == "FOOD CONFIRMATION":
            assert session["nutrition"]["food_name"] == "pizza"

        elif name == "FOLLOW-UP QUESTION":
            assert "AI Explanation" in reply

        elif name == "DIRECT FOOD ASSESSMENT":
            assert session["nutrition"]["food_name"] == "chicken biryani"

        elif name == "UNSUPPORTED FOOD":
            assert session["awaiting_correction"]

        elif name == "FOOD CORRECTION":
            assert session["nutrition"]["food_name"] == "pizza"

        elif name in {"RESET", "FINAL RESET"}:
            assert session["nutrition"] is None
            assert session["pending_food"] is None

        status = "ok"

    except Exception as error:

        reply = str(error)
        status = "error"

    result = {
        "test": name,
        "status": status,
        "reply": reply,
        "elapsed_seconds": round(
            time.monotonic() - started, 3
        )
    }

    results.append(result)

    print(json.dumps(result, indent=2), flush=True)

    (ROOT / "logs/conversation_test_results.json").write_text(
        json.dumps(results, indent=2)
    )

passed = sum(
    item["status"] == "ok"
    for item in results
)

print(f"\nRouting tests passed: {passed}/{len(tests)}")

if passed != len(tests):
    raise SystemExit(1)
