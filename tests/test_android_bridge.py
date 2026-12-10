import json
import sys
from pathlib import Path

root = Path.home() / "freshplate-whatsapp"

sys.path.insert(0, str(root / "backend"))

from android_bridge import request_android

results = {}

def test(name, action, **kwargs):
    print(f"\n========== {name} ==========", flush=True)

    try:
        result = request_android(action, **kwargs)
        results[name] = result
        print(json.dumps(result, indent=2), flush=True)
        return result

    except Exception as exc:
        result = {
            "status": "error",
            "message": str(exc)
        }
        results[name] = result
        print(json.dumps(result, indent=2), flush=True)
        return result


health = test("HEALTH", "health")

if health.get("status") == "ok":

    test(
        "CHICKEN BIRYANI NUTRITION",
        "nutrition",
        food_name="chicken biryani"
    )

    test(
        "PIZZA NUTRITION",
        "nutrition",
        food_name="pizza"
    )

    test(
        "UNSUPPORTED FOOD",
        "nutrition",
        food_name="unknown_test_food"
    )

    dataset = (
        Path.home()
        / "freshplate-device-benchmark"
        / "android_test_images"
    )

    images = sorted(
        (dataset / "pizza").glob("*.jpg")
    )

    if images:
        prediction = test(
            "IMAGE RECOGNITION",
            "recognize",
            image=images[0]
        )

        if prediction.get("status") == "ok":
            test(
                "RECOGNIZED FOOD NUTRITION",
                "nutrition",
                food_name=prediction["food_name"]
            )
    else:
        print("Pizza test image not found")

output = root / "logs" / "android_bridge_results.json"

output.write_text(
    json.dumps(results, indent=2)
)

print("\nResults saved:", output)
