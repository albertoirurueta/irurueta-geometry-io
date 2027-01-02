# USD files of other tools (issue 120)

Source: https://github.com/usd-wg/assets, folder `test_assets/USDZ/<model>`, commit
`091bb5c6f8eb665ad4cf9d6c10025cecc07eda88`. The `.usdz` packages are unchanged and keep their original names. Each one
holds a single layer in the binary crate encoding (USDC, version 0.8.0), written by `usdzconvert preview 0.67` (as its
own metadata says).

Each `usdcat-<model>.usda` is the layer of its package converted to text with `usdcat` (Apple USD Tools 0.25.11), with
no other change. It is derived from the model, so it has its author and licence.

| File | Model | Author, year | Tool | Licence |
|---|---|---|---|---|
| `AnimatedTriangle.usdz` | `AnimatedTriangle` | Not stated | `usdzconvert preview 0.67` | [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) |
| `usdcat-AnimatedTriangle.usda` | `AnimatedTriangle` | Not stated | `usdcat` from the package | [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) |
| `BoxAnimated.usdz` | `BoxAnimated` | Donated by Cesium (http://cesiumjs.org/) for glTF testing, year not stated | `usdzconvert preview 0.67` | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| `usdcat-BoxAnimated.usda` | `BoxAnimated` | Donated by Cesium (http://cesiumjs.org/) for glTF testing, year not stated; converted to text | `usdcat` from the package | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| `RiggedSimple.usdz` | `RiggedSimple` | Donated by Cesium (http://cesiumjs.org/) for glTF testing, year not stated | `usdzconvert preview 0.67` | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| `usdcat-RiggedSimple.usda` | `RiggedSimple` | Donated by Cesium (http://cesiumjs.org/) for glTF testing, year not stated; converted to text | `usdcat` from the package | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |

The other files of this folder were written for the tests of this library (`authored-*`, `usdz-*`) or are their
conversions with `usdcat` (`usdcat-*.usdc`).
