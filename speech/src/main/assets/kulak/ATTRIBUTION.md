# Attribution for ufakzeka-kulak

ufakzeka-kulak is a Turkish speech-to-text model by ufak AI, released under Apache-2.0. It was trained from scratch on the speech recordings and transcripts listed in this file. Each source's licence allows commercial use. This file attributes each dataset once, with its licence, its citation, the changes made and the hours of it that training used; it credits the CC0 and public-domain sources as well.

The recordings themselves are not redistributed with the model; each dataset is available from the link given for it under its own licence. Listing a dataset here does not mean that its authors, contributors, uploaders or publishers endorse the model or ufak AI. Each dataset is offered by its licensors as is, without warranties, as the disclaimer in its licence states.

Training used 1,023,786 utterances, 4,977.44 hours of distinct audio, of which 4,696.21 hours are YouTube recordings through YODAS. Hours count each recording once; the speed-perturbed copies and the repeats of the training mix are not counted again.

Generated 2026-10-22T20:51:06+00:00 from the committed records of the training data.

## Sources

| Source | Licence | Utterances | Hours |
|---|---|---:|---:|
| Mozilla Common Voice Scripted Speech 27.0 Turkish | CC0 1.0 | 64,064 | 67.90 |
| Mozilla Common Voice Spontaneous Speech 5.0 Turkish | CC0 1.0 | 29 | 0.10 |
| antalia-voice-corpus, Antalia (Patientdesk.ai) | CC BY 4.0 | 892 | 4.16 |
| Turkish Speech Corpus (TSC), ISSAI, Nazarbayev University, train split | CC BY 4.0 | 178,087 | 209.06 |
| YODAS through OWSM v4 (espnet/yodas_owsmv4, yodas0.10 and yodas0.00) and YODAS v3 (espnet/yodas3, cut along the Alania spans), Turkish | CC BY 3.0 (audio), CC BY 4.0 (spans) | 780,714 | 4,696.21 |
| Total | | 1,023,786 | 4,977.44 |

## Recordings with human transcripts

### Mozilla Common Voice Scripted Speech 27.0 Turkish

Mozilla Common Voice contributors, Common Voice Scripted Speech 27.0 Turkish. https://mozilladatacollective.com/datasets/cmu5wkah500c2o10719lem8m8. Licence: CC0 1.0 (https://creativecommons.org/publicdomain/zero/1.0/). Used: 64,064 utterances, 67.90 h.

Every clip whose sentence or speaker is in the 27.0 development or test split was removed.

```bibtex
@inproceedings{commonvoice:2020,
  author = {Ardila, R. and Branson, M. and Davis, K. and Henretty, M. and Kohler, M. and Meyer, J. and Morais, R. and Saunders, L. and Tyers, F. M. and Weber, G.},
  title = {Common Voice: A Massively-Multilingual Speech Corpus},
  booktitle = {Proceedings of the 12th Conference on Language Resources and Evaluation (LREC 2020)},
  pages = {4211--4215},
  year = 2020
}
```

### Mozilla Common Voice Spontaneous Speech 5.0 Turkish

Mozilla Common Voice contributors, Common Voice Spontaneous Speech 5.0 Turkish. https://mozilladatacollective.com/datasets/cmu5lzrng00ramh0781xpmrnc. Licence: CC0 1.0 (https://creativecommons.org/publicdomain/zero/1.0/). Used: 29 utterances, 0.10 h.

```bibtex
@inproceedings{commonvoice:2020,
  author = {Ardila, R. and Branson, M. and Davis, K. and Henretty, M. and Kohler, M. and Meyer, J. and Morais, R. and Saunders, L. and Tyers, F. M. and Weber, G.},
  title = {Common Voice: A Massively-Multilingual Speech Corpus},
  booktitle = {Proceedings of the 12th Conference on Language Resources and Evaluation (LREC 2020)},
  pages = {4211--4215},
  year = 2020
}
```

### antalia-voice-corpus, Antalia (Patientdesk.ai)

Antalia (Patientdesk.ai). https://huggingface.co/datasets/cloud0day3/antalia-voice-corpus. Licence: CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/legalcode). Used: 892 utterances, 4.16 h.

The corpus card asks that this audio, and anything trained on it, not be used to impersonate the speaker or any real person or to imply someone said something they did not, nor for fraud, scams, social engineering or political robocalls, and that synthetic speech made from it be disclosed. ufakzeka-kulak is a speech recogniser and produces no speech; users of the model are asked to honour these requests.

```bibtex
@misc{antalia1_2026,
  title  = {Antalia 1: An Open Turkish Text-to-Speech Model from a Rights-Clean Pipeline},
  author = {Saygili, Sezgin and Kaplaner, Emre and Ozgul, Oncel and Koktas, Fikri San},
  year   = {2026},
  note   = {Technical report},
  url    = {https://huggingface.co/datasets/cloud0day3/antalia-voice-corpus}
}
```

### Turkish Speech Corpus (TSC), ISSAI, Nazarbayev University, train split

Turkish Speech Corpus (TSC) by the Institute of Smart Systems and Artificial Intelligence (ISSAI), Nazarbayev University (Mussakhojayeva, Dauletbek, Yeshpanov, Varol, Multilingual Speech Recognition for Turkic Languages, Information 14(2):74, 2023), licensed under CC BY 4.0. https://huggingface.co/datasets/issai/Turkish_Speech_Corpus. Licence text: https://creativecommons.org/licenses/by/4.0/legalcode. Used: 178,087 utterances, 209.06 h.

Only the train split was trained on. The development split chose the transcript and checking models and the checking threshold (see Models used as data tools) and was never trained on; the test split was never r