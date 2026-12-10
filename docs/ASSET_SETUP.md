# Android Asset Setup

The Android source uses the following asset locations.

android/app/src/main/assets/food_classifier/
    food101_labels.txt
    food101_mobilenet_v2.pte

android/app/src/main/assets/freshplate/
    labels.txt
    food_classifier_fp16.tflite

android/app/src/main/assets/mobileclip2/
    food_labels.txt
    food_embeddings.bin
    mobileclip2_s0_image_encoder.pte

android/app/src/main/assets/nutrition/
    nutrition_172_food_mappings.json
    usda_nutrition.db

android/app/src/main/assets/
    preset_models.json

android/app/libs/
    executorch.aar

The food labels and nutritional data are preserved in
the datasets and nutrition directories.

Third-party model and runtime artifacts must be obtained
through authorised distribution.

The exact deployed model hashes are available in
models/model_asset_manifest.csv.

A clean build from this source snapshot has not yet
been independently verified.
