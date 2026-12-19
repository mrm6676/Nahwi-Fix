# NahwiFix — Pitch Deck

**Intelligent Arabic Grammar, Orthography & Accessibility Suite**  
*Android (Kotlin / Jetpack Compose) & Web Workspace*

---

## 1. Business Opportunity
Over **420 million Arabic speakers** communicate digitally every day, yet mainstream writing assistants are built primarily around English and routinely miss core Arabic linguistic rules—including **Hamzat Al-Wasl vs. Al-Qat'**, **Shadda (gemination `ّ`)**, **Ta' Marbuta vs. Ha'**, **Alif Maqsura vs. Ya**, **Tanween Al-Fath**, **subject-verb gender agreement**, **syntactic case endings**, and **Arabic punctuation (`،` `؟` `؛`)**.

**NahwiFix** closes this gap with an Arabic-first proofreading, drafting, and accessibility suite featuring:
- Instant on-device linguistic checking (offline-capable via Room history)
- Context-aware AI grammar and Shadda verification
- Pedagogical Rules Inspector & Arabic Grammar Guide
- One-tap error fixes (single or fix-all)
- **Accessible Reader Mode** with read-aloud TTS and microphone voice transcription

---

## 2. Target Customers
- **Students & Academics (B2C):** University and K-12 learners seeking fast grammar checking with clear Arabic and English rule explanations.
- **Writers, Journalists & Translators (Pro):** Content creators, editors, and legal/government drafters who need Shadda and syntactic precision plus tone-controlled drafting.
- **Accessibility & Voice-First Users:** Readers with visual impairments or reading difficulties using Accessible Reader Mode (adjustable font size, high-contrast view, Arabic TTS, and voice-to-text transcription).
- **Schools, Universities & Publishers (B2B):** Institutions needing multi-seat licenses and REST API integration into LMS or CMS workflows.

---

## 3. Market Potential
- **420M+ Global Speakers:** Arabic is one of the largest internet languages across 22+ MENA countries and the global diaspora.
- **Deep Technical Moat:** Arabic root-and-pattern morphology, clitic prefixes, contextual diacritics (such as Shadda distinguishing *عَلِمَ* vs. *علّم* or *إنّ* vs. *إنْ*), and RTL punctuation create high barriers for generic tools.
- **Digital Transformation Tailwinds:** Growing investment in MENA ed-tech, e-government, and Arabic AI drives strong demand for reliable Arabic writing QA.

---

## 4. Revenue Model
**Freemium SaaS + B2B Licensing:**
- **Basic Plan — $0 / Forever:** Up to 1,000 words per check, core Arabic grammar and punctuation rules, and local offline check history.
- **Pro Plan — $9 / month (Most Popular):** Unlimited checks, deep syntactic & diacritic/Shadda analysis, AI-assisted writing, voice transcription & audio reading, OCR, and PDF/Word export.
- **Enterprise Plan — $29 / month (+ custom institutional licensing):** All Pro features, multi-seat team licenses, REST API access, and 24/7 dedicated support.

---

## 5. Role of the AI Agent
NahwiFix combines deterministic speed with specialized AI agents:
1. **Zero-Latency Local Linguistic Engine:** Single-pass on-device token and phrase scanner catching punctuation, Hamza, common misspellings, and unambiguous Shadda words instantly offline.
2. **Deep Grammar & Shadda Reasoning Agent (`Gemini 3.5 Flash` & `Gemini 3.1 Pro`):** Resolves context-dependent syntax, verb-subject agreement, and contextual Shadda placement, returning exact character spans and bilingual explanations.
3. **Arabic Content Writing Agent (`ALLaM`):** Generates and rewrites Arabic text in selectable tones (*Formal, Creative, Concise, Academic, Persuasive*).
4. **Voice & Accessibility Agent (`Gemini 3.5 Transcribe` + Arabic TTS):** Transcribes spoken audio from Accessible Reader Mode directly into the editor and reads corrected text aloud.
