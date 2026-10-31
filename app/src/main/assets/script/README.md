Simplified/traditional conversion tables.

- `STCharacters.txt`, `STPhrases.txt`, `TWVariants.txt`, `TSCharacters.txt`, `TSPhrases.txt`:
  unmodified from [OpenCC](https://github.com/BYVoid/OpenCC) 1.1.9 (`data/dictionary/`),
  Apache License 2.0 (`OpenCC-LICENSE.txt`). Traditional output follows OpenCC's `s2tw`
  (Taiwan standard characters).
- `LotusSTPhrases.txt`, `LotusTWVariants.txt`: our own corrections for classical Buddhist
  usage, applied after OpenCC's tables. Two rules for 云 "says" live in code (`ChineseScript`):
  kept before a stop or opening quote, and after the one who says it (汝云、經云).
