# Source selection and version audit

## Selected versions in this bundle
- Zira Core **v1.8**: selected over Core v1.7, v1.1 and v1.0 because it is the newest supplied Core archive and contains the expanded memory/product/verification capabilities.
- Android hologram screen: the v1.8 Kotlin file is **byte-for-byte identical** to the v1.9 screen already included from the Wardrobe Android UI v1.2 archive. Keep one copy only.
- Personality Engine **v1.1**: selected over v1.0.
- Wardrobe Android UI **v1.2** and Wardrobe/Personality/Memory integration **v1.1**.
- Perchance bridge **v1.4**.
- Emotional Voice **v1.2**.
- LLM Cache **v1.2 cross-process**: included as a standalone backend package. It is not yet wired into Core's provider router.
- Unity 3D Controller **v2**: retained alongside the separate earlier v1 emotion controller (reference only).

## Additional uploads not copied as active source
- Core v1.7, v1.1 and v1.0 are older Core snapshots. Core v1.8 remains the selected base.
- LLM Cache v1.1 and v1.0 are superseded by v1.2.
- Android Hologram UI v1.8 duplicates the exact Kotlin screen already present as v1.9, so it is not duplicated.
- Unity emotion controller v1 is preserved separately as an optional reference; do not compile both controller classes together.

## LLM Cache v1.2 test result
The included LLM Cache v1.2 tests completed successfully: **11 tests passed**. This validates the standalone cache module only, not its integration with Zira Core.
