# Automix native code

Ported from BitChord (https://github.com/kushagrasinghx/BitChord, GPL-3.0), which in turn ports
Orchard (https://github.com/SFG5453/Orchard, AGPL-3.0) and AutoMix (David Finnegan, AGPL-3.0).

- `analyzer/` and `jni/`: tempo, key and structure analysis, the resampler and the log-mel front end.
  Each file keeps its original header. The Orchard-derived files stay under AGPL-3.0, combined into
  this GPL-3.0 app under AGPLv3 section 13.
- Models, downloaded at runtime: Beat This! (CPJKU, MIT) and open-unmix `umxhq` vocals.
