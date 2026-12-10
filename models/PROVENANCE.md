# Model and Runtime Provenance

## MobileCLIP2

Upstream:
https://github.com/apple/ml-mobileclip

Upstream commit:
48faa0fea4b08d74188b3841771aca6ff2c92852

Apple Machine Learning Research Model is licensed under the Apple Machine Learning Research Model License Agreement.

FreshPlate uses an adapted deployment artifact:
MobileCLIP2-S0 image encoder in ExecuTorch PTE format,
with a separate bank of food text embeddings covering
86 food labels.

The original conversion scripts are not included.
Exact conversion parameters have not been independently
reconstructed.

Use and redistribution are limited to the applicable
research licence conditions.

## OpenCLIP

Upstream:
https://github.com/mlfoundations/open_clip

Commit:
4cc208d3a44a2fb6d6435006a46f520d2ccc29b1

Licence: MIT.

## ExecuTorch

Upstream:
https://github.com/pytorch/executorch

Commit:
7b220c6f4ecc0a8b504a9c516e5643a2cf2d4376

Licence: BSD.

## ExecuTorch Examples

Upstream:
https://github.com/pytorch/executorch-examples

Commit:
975c6d48b46b1ebc9e271c6d0740a4778e4a8ad6

FreshPlate extends the upstream Android Llama example.

## MobileNetV2 and MobileNetV3

The deployed food classifiers use 101 Food101 labels.

MobileNetV2 uses ExecuTorch PTE format.
MobileNetV3 uses FP16 TFLite format.

The original checkpoint provenance and redistribution
permissions have not been fully established.

## Llama 3.2 1B Instruct

Source:
https://huggingface.co/meta-llama/Llama-3.2-1B-Instruct

FreshPlate uses a quantised ExecuTorch deployment artifact.

The model is subject to the applicable Meta Llama licence.
The model weights and tokenizer are not committed to Git.

## Artifact verification

Exact filenames, file sizes and SHA-256 checksums
are recorded in model_asset_manifest.csv.

Upstream licence copies are provided in licenses/.
