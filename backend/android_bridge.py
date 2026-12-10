import json
import subprocess
import time
import uuid
import threading
from pathlib import Path

ADB = "/usr/bin/adb"
PACKAGE = "com.example.executorchllamademo"
ACTIVITY = PACKAGE + "/.FreshPlateBridgeActivity"

LOCK = threading.Lock()


def adb(*args, data=None, timeout=15):
    result = subprocess.run(
        [ADB, *args],
        input=data,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        timeout=timeout,
        check=True,
    )
    return result.stdout


def request_android(action, image=None, food_name=None):

    with LOCK:

        job_id = uuid.uuid4().hex
        folder = f"files/freshplate_bridge/{job_id}"

        request = {"action": action}

        if food_name is not None:
            request["food_name"] = food_name

        print(f"[Bridge] Job: {job_id}", flush=True)

        adb(
            "shell", "run-as", PACKAGE,
            "mkdir", "-p", folder
        )

        adb(
            "shell", "-T",
            f"run-as {PACKAGE} sh -c "
            f"'cat > {folder}/request.json'",
            data=json.dumps(request).encode()
        )

        if image is not None:

            image_bytes = Path(image).read_bytes()

            if not 0 < len(image_bytes) <= 10485760:
                raise ValueError("Invalid image size")

            print(
                f"[Bridge] Sending {len(image_bytes)} bytes",
                flush=True
            )

            adb(
                "shell", "-T",
                f"run-as {PACKAGE} sh -c "
                f"'cat > {folder}/image.jpg'",
                data=image_bytes,
                timeout=60
            )

        print("[Bridge] Launching Android", flush=True)

        started = time.monotonic()

        launch = adb(
            "shell", "am", "start", "-W", "-S",
            "-n", ACTIVITY,
            "--es", "job_id", job_id,
            timeout=20
        ).decode(errors="replace")

        print(launch, flush=True)

        if "Error" in launch or "Exception" in launch:
            raise RuntimeError(launch)

        deadline = time.monotonic() + 180
        attempt = 0

        while time.monotonic() < deadline:

            attempt += 1

            try:

                raw = adb(
                    "shell", "run-as", PACKAGE,
                    "cat", f"{folder}/response.json",
                    timeout=5
                ).decode(errors="replace").strip()

                if not raw:
                    raise ValueError("Empty response")

                result = json.loads(raw)

                if not isinstance(result, dict):
                    raise ValueError("Invalid response")

                if result.get("job_id") != job_id:
                    raise ValueError("Job ID mismatch")

            except (
                subprocess.CalledProcessError,
                subprocess.TimeoutExpired,
                ValueError
            ):
                print(
                    f"[Bridge] Waiting for response: {attempt}",
                    flush=True
                )
                time.sleep(2)
                continue

            result["round_trip_ms"] = round(
                (time.monotonic() - started) * 1000, 2
            )

            print("[Bridge] Valid response received", flush=True)

            try:
                adb(
                    "shell", "run-as", PACKAGE,
                    "rm", "-rf", folder
                )
            except Exception:
                print(
                    "[Bridge] Cleanup failed",
                    flush=True
                )

            return result

        raise TimeoutError(
            f"Android response timed out. "
            f"Preserved job: {job_id}"
        )
