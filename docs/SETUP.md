# FreshPlate Setup Guide

## Requirements

- ARM64 Android smartphone.
- USB debugging enabled.
- Android Debug Bridge available at /usr/bin/adb.
- Java 17.
- Android SDK and compatible Gradle configuration.
- Python 3.10.
- Node.js 22.
- npm.
- Internet connection for WhatsApp integration.

## Android Application

The academic submission includes a tested debug APK.

Install the APK using Android's package installer
or ADB on a compatible device.

The Llama model and tokenizer must be provisioned
separately and selected through the application
model settings.

The Android source uses a local ExecuTorch AAR
and food recognition and nutrition assets.

These assets must be restored from the authorised
local submission package before building.

From the android directory:

    ./gradlew :app:assembleDebug -PuseLocalAar=true

A clean build from the extracted repository has
not yet been independently verified.

## Python Backend

From the repository root:

    python3.10 -m venv .venv
    source .venv/bin/activate
    pip install -r requirements.txt

## WhatsApp Integration

From the repository root:

    cd baileys
    npm ci
    cp .env.example .env

Configure a random API token and an authorised
test sender number in the local .env file.

Generate a random token using:

    python3 -c "import secrets; print(secrets.token_hex(32))"

Link a dedicated test WhatsApp account:

    node pair.mjs

Scan the QR code using WhatsApp Linked Devices.

Never publish .env or auth_info.

Baileys is unofficial and may be subject to
WhatsApp account restrictions.

## Android Native Llama Runner

The WhatsApp pathway expects these files on Android:

    /data/local/tmp/llama/llama_main
    /data/local/tmp/llama/tokenizer.model
    /data/local/tmp/llama/llama3_1B_kv_sdpa_xnn_qe_4_64_1024_embedding_4bit.pte

A compatible ARM64 ExecuTorch native runner and
authorised model files must be provisioned.

The debug APK is required for the ADB bridge.

Check device connectivity:

    /usr/bin/adb devices -l

## Start the Backend

From the repository root:

    source .venv/bin/activate
    cd backend
    uvicorn whatsapp_api:app \
        --env-file ../baileys/.env \
        --host 127.0.0.1 \
        --port 8765 \
        --no-access-log

## Start the WhatsApp Bot

In a second terminal:

    cd baileys
    node freshplate_bot.mjs

The original launcher scripts are also preserved,
but their paths may require adjustment.

## Example Workflow

1. Send a food photograph.
2. Receive a food prediction.
3. Confirm or correct the prediction.
4. Receive nutritional estimates.
5. Ask a nutritional follow-up question.

Commands: HELP, STATUS, RESET and CANCEL.

## Offline Operation

Android food recognition, USDA nutritional
assessment and Llama inference were tested
with airplane mode enabled and Wi-Fi and
mobile data disabled.

WhatsApp communication requires internet access.
