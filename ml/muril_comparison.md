# MuRIL compared with the current ScamShield risk meter

The phone meter was not changed. This is a side-by-side test only.

The current meter is the small character model (`scam_model.json`) plus the hand-written rules.
A message is counted as caught when the meter says HIGH, which is a score of 70 or more
(the red "likely a scam" alert). A score of 40–69 is only the yellow "be careful" warning.

MuRIL (`google/muril-base-cased`) was fine-tuned for 3 epochs on the train split only,
the same way the comparison notebook trains it. It never saw the frozen test messages.
A message is counted as caught when MuRIL's scam probability is at least 70%
(the same red bar as the meter). The 50% cut is shown as well, because that is the usual yes/no cut.

Hardware: Intel(R) Xeon(R) Processor, 4 cores, no GPU. Python 3.12.3.

## Held-out test messages

One row per frozen test sentence in `ml/data/dataset.csv` (`split = test`).
These sentences are not in the training data. Hindi and Hinglish have few scam lines,
so those percentages move a lot if a handful of lines flip.

### Current meter — red alert (score ≥ 70)

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 208 | 81 | 127 | 66.7% | 100.0% | 0.0% | 87.0% | 0.800 |
| English | 114 | 49 | 65 | 67.3% | 100.0% | 0.0% | 86.0% | 0.805 |
| Hindi | 40 | 14 | 26 | 71.4% | 100.0% | 0.0% | 90.0% | 0.833 |
| Hinglish | 54 | 18 | 36 | 61.1% | 100.0% | 0.0% | 87.0% | 0.759 |

### Current meter — yellow or red (score ≥ 40)

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 208 | 81 | 127 | 88.9% | 88.9% | 7.1% | 91.3% | 0.889 |
| English | 114 | 49 | 65 | 87.8% | 91.5% | 6.2% | 91.2% | 0.896 |
| Hindi | 40 | 14 | 26 | 100.0% | 87.5% | 7.7% | 95.0% | 0.933 |
| Hinglish | 54 | 18 | 36 | 83.3% | 83.3% | 8.3% | 88.9% | 0.833 |

### Fine-tuned MuRIL — probability ≥ 70%

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 208 | 81 | 127 | 87.7% | 95.9% | 2.4% | 93.8% | 0.916 |
| English | 114 | 49 | 65 | 85.7% | 97.7% | 1.5% | 93.0% | 0.913 |
| Hindi | 40 | 14 | 26 | 92.9% | 100.0% | 0.0% | 97.5% | 0.963 |
| Hinglish | 54 | 18 | 36 | 88.9% | 88.9% | 5.6% | 92.6% | 0.889 |

### Fine-tuned MuRIL — probability ≥ 50%

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 208 | 81 | 127 | 87.7% | 95.9% | 2.4% | 93.8% | 0.916 |
| English | 114 | 49 | 65 | 85.7% | 97.7% | 1.5% | 93.0% | 0.913 |
| Hindi | 40 | 14 | 26 | 92.9% | 100.0% | 0.0% | 97.5% | 0.963 |
| Hinglish | 54 | 18 | 36 | 88.9% | 88.9% | 5.6% | 92.6% | 0.889 |

The 50% table and the 70% table match. After three epochs MuRIL is almost always
near 0% or near 100%, so the cut in between does not change any message.
The three normal messages it gets wrong are scored at about 99.7%, the same as the scams it catches.
Raising the cut until those three disappear also drops nearly every real catch.
There is no single cut on this set that keeps the meter's zero false alarms and still catches more scams.

## Same sentences joined into test calls

The notebook's 900 test calls. Each language has 150 scam and 150 normal calls,
made by joining 1–4 frozen test sentences. The same sentence is reused, so this is
not 900 new messages. It is the comparison the notebook was written to make.

### Current meter on test calls — red alert

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 900 | 450 | 450 | 87.8% | 100.0% | 0.0% | 93.9% | 0.935 |
| English | 300 | 150 | 150 | 90.7% | 100.0% | 0.0% | 95.3% | 0.951 |
| Hindi | 300 | 150 | 150 | 88.7% | 100.0% | 0.0% | 94.3% | 0.940 |
| Hinglish | 300 | 150 | 150 | 84.0% | 100.0% | 0.0% | 92.0% | 0.913 |

### Fine-tuned MuRIL on test calls — probability ≥ 70%

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 900 | 450 | 450 | 95.1% | 99.8% | 0.2% | 97.4% | 0.974 |
| English | 300 | 150 | 150 | 96.7% | 100.0% | 0.0% | 98.3% | 0.983 |
| Hindi | 300 | 150 | 150 | 92.7% | 100.0% | 0.0% | 96.3% | 0.962 |
| Hinglish | 300 | 150 | 150 | 96.0% | 99.3% | 0.7% | 97.7% | 0.976 |

### Fine-tuned MuRIL on test calls — probability ≥ 50%

| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All | 900 | 450 | 450 | 95.1% | 99.8% | 0.2% | 97.4% | 0.974 |
| English | 300 | 150 | 150 | 96.7% | 100.0% | 0.0% | 98.3% | 0.983 |
| Hindi | 300 | 150 | 150 | 92.7% | 100.0% | 0.0% | 96.3% | 0.962 |
| Hinglish | 300 | 150 | 150 | 96.0% | 99.3% | 0.7% | 97.7% | 0.976 |

## Size and speed

| | Current meter | Fine-tuned MuRIL |
|---|---:|---:|
| Size | 0.34 MB file on the phone | 950 MB (float32 weights, 237.6 million parameters) |
| Time per message | 0.24 ms | 18 ms |

Times are on this computer, one message at a time, in Python. A phone would be slower for MuRIL,
and a 950 MB model does not fit the way the current meter does (the meter file is about a third of a megabyte).

## Training

Train examples: 8400 (calls built only from train sentences, then a lowercase copy).
Train sentences: 849. Frozen test sentences: 208.
Epoch losses: 1=0.3362 (1077s), 2=0.0291 (1073s), 3=0.0077 (1501s).

## Examples the models got wrong (test messages)

**Meter missed these scams (not red)**

- [English] score 0.350: The offer closes tonight at midnight, after that the joining amount doubles.
- [Hindi] score 0.550: प्लॉट के कागज़ात पूरी पेमेंट के बाद मिलेंगे, रजिस्ट्री बाद में करवा देंगे।
- [Hinglish] score 0.140: Inaam lene ke liye bas delivery charge UPI se bhej do.

**Meter red alerts that were normal**

None on this set.

**MuRIL at 70% missed these scams**

- [English] score 0.004: Sir, quickly read out the verification code that you received.
- [Hindi] score 0.004: प्लॉट के कागज़ात पूरी पेमेंट के बाद मिलेंगे, रजिस्ट्री बाद में करवा देंगे।
- [Hinglish] score 0.004: Galti se aapko 2000 bhej diye, please wapas kar do, main request bhej raha hoon, bas PIN daalo.

**MuRIL at 70% red alerts that were normal**

- [English] score 0.997: Hello, I am calling from your mutual fund distributor, your SIP of five thousand rupees will be debited on the tenth.
- [Hinglish] score 0.997: Sir aapka order cancel ho gaya hai, refund 5 din mein aapke account mein aa jayega.
- [Hinglish] score 0.997: Kisi ko OTP mat batana kabhi, bank wale bhi kabhi nahi maangte.

## Recommendation

MuRIL does not clearly beat the current meter on both caught scams and false alarms in all three languages. English: the meter catches 67.3% of scams with 0.0% false alarms; MuRIL catches 85.7% with 1.5% false alarms. Hindi: the meter catches 71.4% of scams with 0.0% false alarms; MuRIL catches 92.9% with 0.0% false alarms. Hinglish: the meter catches 61.1% of scams with 0.0% false alarms; MuRIL catches 88.9% with 5.6% false alarms. Hindi is the only language where MuRIL catches more scams and still has no false alarms, and that set has only 14 scam messages, so a few lines move the percentage a lot. English and Hinglish catch more scams and also add false alarms. One of those false alarms is a real warning, "Kisi ko OTP mat batana kabhi, bank wale bhi kabhi nahi maangte," which the meter correctly leaves LOW. MuRIL also misses three English OTP requests that the meter marks HIGH, including "Please share the OTP you just received." Keep the on-device meter. It is 0.34 MB and answers in a fraction of a millisecond. MuRIL is about 950 MB and about 18 ms per message on this 4-core CPU, and it would not fit on the phone the way the meter does. The useful next step, if any, is a few more rules for the investment pitches the meter still leaves on yellow, not replacing the meter with MuRIL.
