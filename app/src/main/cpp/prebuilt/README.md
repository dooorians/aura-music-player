# libopus.so (arm64-v8a)

Copie exacte de `/apex/com.android.media.swcodec/lib64/libopus.so` du téléphone (iKKO, Android 14),
la bibliothèque dont se sert le décodeur Opus du système (`c2.android.opus.decoder`). Une seule
retouche : l'entrée `NEEDED libc++.so` (bibliothèque que l'appli n'a pas le droit de charger, et
dont aucun symbole n'est utilisé) pointe sur `libc.so`. Le code machine est intact, donc le son
décodé dans l'appli est celui du système, au bit près.

- SHA-256 d'origine : 7d97f705f9b824a2d3b09f59c108d4b2ad36050dfdc7cc7fe2d0c42b9ed25295
- Licence : BSD 3 clauses (Xiph.Org, projet Opus).
