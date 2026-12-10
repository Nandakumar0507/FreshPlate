import json
import re
import shlex
import subprocess
import time

from android_bridge import LOCK

ADB = "/usr/bin/adb"
PACKAGE = "com.example.executorchllamademo"

DIRECTORY = "/data/local/tmp/llama"

EXECUTABLE = f"{DIRECTORY}/llama_main"

MODEL = (
    f"{DIRECTORY}/"
    "llama3_1B_kv_sdpa_xnn_qe_4_64_1024_embedding_4bit.pte"
)

TOKENIZER = f"{DIRECTORY}/tokenizer.model"

ASSISTANT_HEADER = (
    "<|start_header_id|>assistant<|end_header_id|>\n\n"
)

SYSTEM_PROMPT = (
    "You are FreshPlate, a food and nutrition information assistant. "
    "Give short, cautious and factual answers. "
    "Use supplied USDA values without changing them. "
    "Never invent missing nutritional values. "
    "A single meal cannot determine whether a person's overall diet "
    "is sufficient for muscle gain or weight loss. "
    "Protein supports muscle maintenance and growth alongside "
    "resistance exercise and adequate overall nutrition. "
    "Do not judge a meal as insufficient without relevant context. "
    "Do not diagnose diseases or prescribe treatments. "
    "Food portions and nutrient values are estimates. "
    "Answer in two or three concise sentences."
)


def clean_input(value, limit=600):

    value = str(value)

    value = re.sub(
        r"<\|[^|]*\|>",
        "",
        value
    )

    return value.strip()[:limit]


def build_prompt(question, nutrition=None):

    question = clean_input(question)

    if not question:
        raise ValueError("Question is empty")

    if nutrition and nutrition.get("status") == "ok":

        food = clean_input(
            nutrition["food_name"],
            100
        )

        serving = nutrition.get("serving_grams")

        serving_text = (
            f"{serving} g"
            if serving
            else "Unknown recipe yield"
        )

        context = (
            f"Food: {food}\n"
            f"Assumed serving: {serving_text}\n"
            f"Calories: {nutrition['calories_kcal']:.2f} kcal\n"
            f"Protein: {nutrition['protein_g']:.2f} g\n"
            f"Carbohydrates: "
            f"{nutrition['carbohydrates_g']:.2f} g\n"
            f"Fat: {nutrition['fat_g']:.2f} g\n"
            "These are estimated USDA-based values.\n"
        )

    else:

        context = (
            "No verified meal nutrition values are available. "
            "Do not invent numerical meal values.\n"
        )

    user = context + f"Question: {question}"

    return (
        "<|begin_of_text|>"
        "<|start_header_id|>system<|end_header_id|>\n\n"
        + SYSTEM_PROMPT
        + "<|eot_id|>"
        "<|start_header_id|>user<|end_header_id|>\n\n"
        + user
        + "<|eot_id|>"
        + ASSISTANT_HEADER
    )


def ask_llama(question, nutrition=None):

    prompt = build_prompt(question, nutrition)

    args = [
        EXECUTABLE,
        f"--model_path={MODEL}",
        f"--tokenizer_path={TOKENIZER}",
        f"--prompt={prompt}",
        "--temperature=0.0",
        "--max_new_tokens=96",
        "--seq_len=512",
        "--num_bos=0",
        "--num_eos=0",
    ]

    command = " ".join(
        shlex.quote(arg) for arg in args
    )

    with LOCK:

        subprocess.run(
            [ADB, "shell", "am", "force-stop", PACKAGE],
            check=True,
            capture_output=True,
            timeout=15,
        )

        started = time.monotonic()

        result = subprocess.run(
            [ADB, "shell", command],
            capture_output=True,
            text=True,
            errors="replace",
            timeout=240,
        )

        elapsed = time.monotonic() - started

    if result.returncode != 0:

        raise RuntimeError(
            "Android Llama execution failed: "
            + result.stderr[-1000:]
        )

    output = result.stdout.replace("\r\n", "\n")

    if ASSISTANT_HEADER not in output:
        raise RuntimeError(
            "Assistant output header not found"
        )

    answer = output.split(
        ASSISTANT_HEADER, 1
    )[1]

    answer = answer.split(
        "PyTorchObserver", 1
    )[0]

    answer = re.split(
        r"<\|(?:eot_id|end_of_text|eom_id|start_header_id)\|>",
        answer,
        maxsplit=1,
    )[0]

    answer = re.sub(
        r"<\|[^|]*\|>",
        "",
        answer
    ).strip()

    if not answer:
        raise RuntimeError(
            "Llama returned an empty answer"
        )

    stats = {}

    match = re.search(
        r"PyTorchObserver\s+(\{[^\n]+\})",
        output
    )

    if match:

        stats = json.loads(match.group(1))

        load_ms = (
            stats["model_load_end_ms"]
            - stats["model_load_start_ms"]
        )

        generation_ms = (
            stats["inference_end_ms"]
            - stats["prompt_eval_end_ms"]
        )

        stats["model_load_seconds"] = round(
            load_ms / 1000, 3
        )

        stats["generation_seconds"] = round(
            generation_ms / 1000, 3
        )

        if generation_ms > 0:

            stats["tokens_per_second"] = round(
                stats["generated_tokens"]
                * 1000 / generation_ms,
                3
            )

    memory = re.search(
        r"RSS after loading model:\s+([\d.]+)\s+MiB",
        result.stderr
    )

    if memory:

        stats["model_rss_mib"] = float(
            memory.group(1)
        )

    return {
        "status": "ok",
        "answer": answer,
        "model": "Llama 3.2 1B Instruct",
        "runtime": "ExecuTorch",
        "execution": "android",
        "grounded": bool(
            nutrition
            and nutrition.get("status") == "ok"
        ),
        "elapsed_seconds": round(elapsed, 3),
        "stats": stats,
    }
