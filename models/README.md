# FreshPlate Model Assets

The deployed system uses:

- MobileNetV2 Food101, ExecuTorch PTE
- MobileNetV3 Food101, FP16 TFLite
- MobileCLIP2-S0 image encoder, ExecuTorch PTE
- MobileCLIP2 food text embeddings
- Llama 3.2 1B Instruct, quantised ExecuTorch PTE

Exact artifact filenames, sizes and SHA-256 checksums
are recorded in model_asset_manifest.csv.

Original custom training and export scripts are not
included in this source snapshot.

Third-party model weights, runtime binaries and other
restricted assets require appropriate redistribution
permissions before publication.

Llama model source:
https://huggingface.co/meta-llama/Llama-3.2-1B-Instruct

ExecuTorch:
https://github.com/pytorch/executorch

MobileCLIP:
https://github.com/apple/ml-mobileclip
