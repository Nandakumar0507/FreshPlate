import json
import sys
from pathlib import Path

ROOT = Path.home() / "freshplate-whatsapp"

sys.path.insert(0, str(ROOT / "backend"))

from llama_bridge import ask_llama

bridge_results = json.loads(
    (ROOT / "logs/android_bridge_results.json").read_text()
)

tests = [
    (
        "BIRYANI MUSCLE BUILDING",
        "How can the protein in this meal contribute "
        "to muscle growth?",
        bridge_results["CHICKEN BIRYANI NUTRITION"],
    ),
    (
        "PIZZA NUTRITION EXPLANATION",
        "Explain the nutritional values of this meal.",
        bridge_results["PIZZA NUTRITION"],
    ),
    (
        "GENERAL NUTRITION QUESTION",
        "Why is protein important in a balanced diet?",
        None,
    ),
]

results = {}

for name, question, nutrition in tests:

    print(f"\n========== {name} ==========", flush=True)

    try:

        result = ask_llama(
            question,
            nutrition
        )

    except Exception as error:

        result = {
            "status": "error",
            "message": str(error)
        }

    results[name] = result

    print(
        json.dumps(result, indent=2),
        flush=True
    )

    (ROOT / "logs/llama_bridge_results.json").write_text(
        json.dumps(results, indent=2)
    )

passed = sum(
    result["status"] == "ok"
    for result in results.values()
)

print(f"\nExecution tests passed: {passed}/{len(tests)}")

if passed != len(tests):
    raise SystemExit(1)
