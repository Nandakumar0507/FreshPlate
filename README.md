# FreshPlate

## Food Recognition and Nutritional Assessment

FreshPlate is an academic multimodal AI prototype
developed for the PPC1 project.

It combines food image recognition, offline nutritional
assessment and on-device natural language reasoning
on an ARM64 Android smartphone.

The system provides a standalone Android application
and a WhatsApp-based conversational interface.

## Key Features

- Food recognition using MobileCLIP2.
- MobileNetV2 fallback food classifier.
- Experimental MobileNetV3 FP16 classifier.
- User confirmation and correction of predictions.
- Offline USDA FoodData Central nutritional database.
- Estimated calories, protein, carbohydrates and fat.
- Llama 3.2 1B Instruct running through ExecuTorch.
- Context-aware nutritional explanations.
- WhatsApp image and text interaction.
- Authenticated local FastAPI backend.
- Offline Android inference.

## Architecture

```mermaid
flowchart TD
    A[WhatsApp User] <--> B[Baileys Node.js Bot]
    B <--> C[Authenticated FastAPI Backend]
    C <--> D[USB ADB Android Bridge]
    D --> E[Food Recognition]
    D --> F[Offline USDA Database]
    C <--> G[Native Android Llama Runner]
    H[Standalone Android App] --> E
    H --> F
    H --> I[Integrated Llama Module]
    G --> J[ExecuTorch Runtime]
    I --> J
```

## Technology Stack

| Component | Technology |
|---|---|
| Android | Kotlin and Jetpack Compose |
| Device architecture | ARM64 |
| Primary vision model | MobileCLIP2 |
| Fallback classifier | MobileNetV2 |
| Experimental classifier | MobileNetV3 FP16 |
| Language model | Llama 3.2 1B Instruct |
| AI runtime | ExecuTorch |
| CPU acceleration | XNNPACK |
| Nutrition database | USDA FoodData Central / SQLite |
| Backend | Python and FastAPI |
| WhatsApp integration | Baileys and Node.js |
| Device communication | USB / Android Debug Bridge |

## Repository Structure

| Directory | Description |
|---|---|
| android/ | Android application source |
| backend/ | Python backend and inference bridges |
| baileys/ | WhatsApp integration |
| datasets/ | Dataset resources and documentation |
| demo/ | Demonstration videos |
| docs/ | Technical and setup documentation |
| evaluation/ | Experimental results and evidence |
| licenses/ | Third-party licence information |
| model_development/ | Model development resources |
| models/ | Model assets and provenance |
| nutrition/ | Nutrition database and mappings |
| runtime/ | Runtime resources |
| tests/ | Functional test scripts |

## Evaluation Results

### Food Recognition

| Model and evaluation scope | Result |
|---|---:|
| MobileCLIP2, full 101-image set | 13/101 (12.87%) |
| MobileCLIP2, 15 shared classes | 13/15 (86.67%) |
| MobileNetV3, full-set Top-1 | 54/101 (53.47%) |
| MobileNetV3, full-set Top-3 | 74/101 (73.27%) |

The benchmark used one image per Food-101 category.
It is not the complete official Food-101 test split.

MobileCLIP2 and Food-101 have different label
vocabularies. Shared-class and full-set results
must therefore be interpreted separately.

The benchmark combines two measurement sessions.
Thirteen records were reconstructed from malformed
output, and four missing categories were subsequently
evaluated.

### Functional Evaluation

| Evaluation | Result |
|---|---:|
| Android bridge | 6/6 |
| Conversation management | 10/10 |
| Authenticated API | 5/5 |
| Live WhatsApp requests | 10/10 |
| Offline functionality | 4/4 |
| Manual standalone Android verification | 8/8 |

### Performance

- Mean WhatsApp bot processing time: 4.9777 seconds.
- Mean food image request processing: 14.136 seconds.
- Mean WhatsApp reply submission: 63.2 milliseconds.
- Mean Llama generation speed across three tests:
  approximately 12.34 tokens per second.
- Offline Llama generation speed: 6.86 tokens per second.
- Observed offline Llama RSS: approximately 1099 MiB.

WhatsApp reply submission is not equivalent to
recipient delivery latency.

## Tested Hardware

- Smartphone: realme 14 Pro+ 5G (RMX5051).
- Android version: 16.
- Architecture: ARM64-v8a.
- Android minimum SDK: 28.
- Android target SDK: 35.
- Application version: 1.0.

## Installation

See [Setup Documentation](docs/SETUP.md) for
prerequisites and installation instructions.

The tested APK, quantised Llama model, tokenizer,
native runner and checksums are available through
the published FreshPlate v1.0.0 GitHub Release.

### Release Downloads

| Resource | Download |
|---|---|
| FreshPlate v1.0.0 | [Official Release](https://github.com/Nandakumar0507/FreshPlate/releases/tag/v1.0.0) |
| Android APK | [Download APK](https://github.com/Nandakumar0507/FreshPlate/releases/download/v1.0.0/FreshPlate-v1.0-tested-debug.apk) |
| Llama 3.2 1B model | [Download PTE](https://github.com/Nandakumar0507/FreshPlate/releases/download/v1.0.0/llama3_1B_kv_sdpa_xnn_qe_4_64_1024_embedding_4bit.pte) |
| Tokenizer | [Download Tokenizer](https://github.com/Nandakumar0507/FreshPlate/releases/download/v1.0.0/tokenizer.model) |
| Native Llama runner | [Download Runner](https://github.com/Nandakumar0507/FreshPlate/releases/download/v1.0.0/llama_main) |
| SHA-256 checksums | [Download Checksums](https://github.com/Nandakumar0507/FreshPlate/releases/download/v1.0.0/SHA256SUMS.txt) |

The APK is a tested academic debug build targeting
ARM64 Android devices.

The Llama model requires separate configuration
as described in the setup documentation.

To verify downloaded release files, run:

    sha256sum -c SHA256SUMS.txt

Third-party assets remain subject to their
respective licences and redistribution conditions.

## Demonstration Videos

| Demonstration | Video |
|---|---|
| Standalone Android application | [Android APK Demo](demo/FreshPlate_APK_Demonstration.mp4) |
| WhatsApp integration | [WhatsApp Demo](demo/FreshPlate_WhatsApp_Demonstration.mp4) |

See [Demonstration Documentation](demo/README.md)
for further details.

## Limitations

- Nutrition values are estimates based on assumed
  servings or reference recipes.
- Portion weight is not measured from photographs.
- Food recognition is limited by supported labels.
- Similarity scores are not calibrated probabilities.
- The regional food benchmark was not performed.
- Llama may generate unsupported ingredient claims
  or nutritional interpretations.
- WhatsApp requires internet connectivity.
- The WhatsApp prototype requires a laptop and
  USB-connected Android smartphone.
- Baileys is an unofficial WhatsApp integration.
- Conversation state is held in memory.
- Functional test results do not establish
  production reliability or clinical validity.
- Clean installation on a second device has not
  been verified.

## Disclaimer

FreshPlate is an academic research prototype.
It provides general nutritional information and
is not a medical diagnostic or treatment system.

## Acknowledgements

FreshPlate builds upon the upstream ExecuTorch
Android LlamaDemo application.

Third-party software, models and datasets retain
their respective licences and usage conditions.

See THIRD_PARTY_NOTICES.md for attribution details.


## Additional submission resources

| Resource | Location |
|---|---|
| Dataset documentation | [datasets](datasets/) |
| Benchmark image manifest | [Manifest](datasets/benchmark/test_image_manifest.csv) |
| Model provenance | [Provenance](models/PROVENANCE.md) |
| Model checksums | [Model manifest](models/model_asset_manifest.csv) |
| Nutrition database and mappings | [nutrition](nutrition/) |
| Nutrition development history | [Development](nutrition/development/) |
| Nutrition validation | [Validation](nutrition/validation/) |
| Experimental evidence | [evaluation](evaluation/) |
| Third-party licences | [licenses](licenses/) |
| APK information | [APK documentation](docs/APK_RELEASE.md) |
| Demonstration videos | [demo](demo/) |

### Reproducibility limitations

The complete Food101 image dataset and original custom
model training and export scripts are not included.

The source snapshot does not independently reproduce
the entire model training and conversion pipeline.

Selected model assets and benchmark resources are
provided in the repository and release package.
Additional third-party resources may require separate
acquisition and remain subject to their licence terms.

The Android source requires the corresponding model
assets and runtime before a complete build is possible.

### Research use

FreshPlate is a non-commercial academic research
prototype. Nutritional assessments are approximate
and are not clinical measurements.

Apple Machine Learning Research Model is licensed under the Apple Machine Learning Research Model License Agreement.
