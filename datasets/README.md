# FreshPlate Datasets

FreshPlate uses food classification labels, a Food101
benchmark subset and USDA FoodData Central nutritional data.

## Food101

Original dataset:
https://data.vision.ee.ethz.ch/cvl/datasets_extra/food-101/

Food101 contains 101 food categories and 101,000 images.

The repository includes the food classification labels
used by the deployed MobileNet models.

The complete Food101 image dataset is not bundled in
this source snapshot.

## Benchmark subset

The evaluation uses 101 images, one per Food101 class.

The exact image paths, file sizes and SHA-256 checksums
are recorded in:

benchmark/test_image_manifest.csv

This is a limited evaluation subset, not the complete
official Food101 test split.

## MobileCLIP2

The deployed MobileCLIP2 configuration uses 86 food labels.

These labels are preserved in mobileclip2/food_labels.txt.

## USDA FoodData Central

Source:
https://fdc.nal.usda.gov/

The application uses a local SQLite nutritional database
and a curated catalogue of 172 food mappings.

Nutritional estimates use reference serving sizes or
assumed recipes. They are not measured from image weight.
