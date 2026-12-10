# FreshPlate Experimental Evaluation

## Food recognition

The final benchmark contains 101 images, one per
Food101 class.

The original benchmark run was interrupted and its CSV
contained malformed records.

The recovery process preserved 84 intact records and
reconstructed 13 additional records, giving 97 records.

Four missing images were evaluated separately.

The final merged dataset contains 101 unique records.

The raw CSV, recovery audit, recovered records,
additional four records and final merged results
are preserved for transparency.

The evaluation is not the full official Food101 test set.

MobileCLIP2 and MobileNetV3 have different label coverage.
A separate comparison over 15 shared classes is provided.

## Android bridge

Six component execution tests were completed successfully.

## Llama

Three inference execution tests were completed successfully.

Successful execution does not establish factual accuracy.
Some generated responses contained unsupported claims.

## Conversation routing

Ten conversation routing tests passed.

## WhatsApp

Ten requests were successfully processed, including
two image requests and eight text requests.

Recorded timings measure bot processing and reply
submission, not confirmed recipient delivery.

## Offline evaluation

Four component tests passed while smartphone Wi-Fi
and mobile data were disabled.

The WhatsApp transport itself requires connectivity.

## Standalone Android verification

Eight manual application checks were reported as passed.

These checks were manually verified rather than
independently instrumented.

## Privacy

Raw connectivity dumps, private WhatsApp credentials
and authentication sessions are excluded.
