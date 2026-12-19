const http = require('http');
const https = require('https');
const fs = require('fs');
const path = require('path');

const PORT = process.env.DEFAULT_APP_PORT || (process.env.PORT && process.env.PORT !== '8080' ? process.env.PORT : 3000);

// Path to main index.html
const indexPath = path.join(__dirname, 'index.html');

const server = http.createServer((req, res) => {
  if (req.url === '/health' || req.url === '/api/health') {
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('OK');
    return;
  }
  const reqUrl = req.url || '/';

  // Gemini 3.5 Transcribe audio transcription endpoint
  if (req.method === 'POST' && reqUrl.split('?')[0] === '/api/transcribe') {
    let body = '';
    const MAX_BODY = 26 * 1024 * 1024;
    req.on('data', (chunk) => {
      body += chunk;
      if (body.length > MAX_BODY) {
        res.writeHead(413, { 'Content-Type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ error: 'Audio payload exceeds 20 MB limit' }));
        req.destroy();
      }
    });
    req.on('end', () => {
      try {
        const parsedBody = JSON.parse(body || '{}');
        const audioBase64 = (parsedBody.audioBase64 || '').trim();
        const mimeType = (parsedBody.mimeType || 'audio/webm').split(';')[0].trim();
        const lang = parsedBody.lang || 'ar';

        if (!audioBase64) {
          res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ error: 'Missing audio data' }));
          return;
        }

        let apiKey = (process.env.GEMINI_API_KEY || '').trim();
        if (!apiKey) {
          const envPath = path.join(__dirname, '.env');
          if (fs.existsSync(envPath)) {
            const envContent = fs.readFileSync(envPath, 'utf8');
            const match = envContent.match(/^GEMINI_API_KEY\s*=\s*(.+)$/m);
            if (match && match[1]) {
              apiKey = match[1].trim().replace(/^["']|["']$/g, '');
            }
          }
        }

        if (!apiKey || apiKey === 'YOUR_GEMINI_API_KEY' || apiKey.startsWith('YOUR_')) {
          res.writeHead(503, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({
            error: lang === 'ar'
              ? 'مفتاح GEMINI_API_KEY غير مضبوط في متغيرات البيئة.'
              : 'GEMINI_API_KEY is not configured on the server.'
          }));
          return;
        }

        const promptText = lang === 'ar'
          ? 'فرّغ الكلام المسموع في هذا التسجيل الصوتي إلى نص مكتوب بدقة، مع علامات الترقيم المناسبة. أرجع النص المفرّغ فقط.'
          : 'Transcribe all spoken words in this audio recording accurately with proper punctuation. Return only the transcription.';

        const payload = JSON.stringify({
          systemInstruction: {
            parts: [{
              text: 'You are an accurate speech-to-text transcription engine. Transcribe spoken audio faithfully in its spoken language and return ONLY the transcribed text.'
            }]
          },
          contents: [{
            parts: [
              { inlineData: { mimeType, data: audioBase64 } },
              { text: promptText }
            ]
          }],
          generationConfig: { temperature: 0.0 }
        });

        const apiReq = https.request(
          `https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-transcribe:generateContent?key=${encodeURIComponent(apiKey)}`,
          {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'Content-Length': Buffer.byteLength(payload)
            }
          },
          (apiRes) => {
            let apiData = '';
            apiRes.on('data', (d) => { apiData += d; });
            apiRes.on('end', () => {
              try {
                const jsonRes = JSON.parse(apiData || '{}');
                if (apiRes.statusCode >= 400) {
                  const errText = jsonRes.error?.message || `Gemini HTTP ${apiRes.statusCode}`;
                  res.writeHead(apiRes.statusCode, { 'Content-Type': 'application/json; charset=utf-8' });
                  res.end(JSON.stringify({ error: errText }));
                  return;
                }
                const parts = jsonRes.candidates?.[0]?.content?.parts || [];
                const transcript = parts.map((p) => p.text || '').join('').trim();
                if (!transcript) {
                  res.writeHead(422, { 'Content-Type': 'application/json; charset=utf-8' });
                  res.end(JSON.stringify({
                    error: lang === 'ar' ? 'لم يتم اكتشاف كلام واضح في التسجيل.' : 'No clear speech detected.'
                  }));
                  return;
                }
                res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
                res.end(JSON.stringify({ transcript, model: 'gemini-3.5-transcribe' }));
              } catch (parseErr) {
                res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
                res.end(JSON.stringify({ error: parseErr.message }));
              }
            });
          }
        );

        apiReq.on('error', (err) => {
          res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ error: err.message }));
        });
        apiReq.write(payload);
        apiReq.end();
      } catch (e) {
        res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ error: e.message }));
      }
    });
    return;
  }

  // Gemini 3.5 Flash Full Tashkeel & Arabic Photo OCR endpoints
  if (req.method === 'POST' && (reqUrl.split('?')[0] === '/api/tashkeel' || reqUrl.split('?')[0] === '/api/ocr')) {
    const endpointPath = reqUrl.split('?')[0];
    let body = '';
    const MAX_BODY = 12 * 1024 * 1024;
    req.on('data', (chunk) => {
      body += chunk;
      if (body.length > MAX_BODY) {
        res.writeHead(413, { 'Content-Type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ error: 'Payload exceeds limit' }));
        req.destroy();
      }
    });
    req.on('end', () => {
      try {
        const parsedBody = JSON.parse(body || '{}');
        const lang = parsedBody.lang || 'ar';
        let apiKey = (process.env.GEMINI_API_KEY || '').trim();
        if (!apiKey) {
          const envPath = path.join(__dirname, '.env');
          if (fs.existsSync(envPath)) {
            const envContent = fs.readFileSync(envPath, 'utf8');
            const match = envContent.match(/^GEMINI_API_KEY\s*=\s*(.+)$/m);
            if (match && match[1]) apiKey = match[1].trim().replace(/^["']|["']$/g, '');
          }
        }
        if (!apiKey || apiKey === 'YOUR_GEMINI_API_KEY' || apiKey.startsWith('YOUR_')) {
          res.writeHead(503, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({
            error: lang === 'ar' ? 'مفتاح GEMINI_API_KEY غير مضبوط في متغيرات البيئة.' : 'GEMINI_API_KEY is not configured.'
          }));
          return;
        }

        let payloadObj;
        if (endpointPath === '/api/tashkeel') {
          const text = (parsedBody.text || '').trim().slice(0, 12000);
          if (!text) {
            res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
            res.end(JSON.stringify({ error: 'Missing text' }));
            return;
          }
          payloadObj = {
            systemInstruction: { parts: [{ text: 'أنت خبير ضبط وتشكيل النصوص العربية الكامل. اضبط النص بالتشكيل الكامل الصحيح نحوياً وصرفياً مع الشدّة والتنوين دون تغيير المعنى ودون شرح. أرجع النص المشكول فقط.' }] },
            contents: [{ parts: [{ text: `شكّل النص العربي التالي تشكيلاً كاملاً دقيقاً:\n\n${text}` }] }],
            generationConfig: { temperature: 0.05 }
          };
        } else {
          const imageBase64 = (parsedBody.imageBase64 || '').trim();
          const mimeType = (parsedBody.mimeType || 'image/jpeg').split(';')[0].trim();
          if (!imageBase64 || !mimeType.startsWith('image/')) {
            res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
            res.end(JSON.stringify({ error: 'Invalid or missing image data' }));
            return;
          }
          payloadObj = {
            systemInstruction: { parts: [{ text: 'You are a high-accuracy Arabic and multilingual OCR engine. Extract all visible text faithfully and return ONLY the extracted text without markdown fences or commentary.' }] },
            contents: [{
              parts: [
                { inlineData: { mimeType, data: imageBase64 } },
                { text: lang === 'ar' ? 'استخرج النص العربي (وأي نص مرئي) من هذه الصورة بدقة كاملة مع علامات الترقيم وتقسيم الفقرات. أرجع النص المستخرج فقط.' : 'Extract all visible Arabic (and other) text from this image accurately, preserving paragraphs and punctuation. Return only the text.' }
              ]
            }],
            generationConfig: { temperature: 0.0 }
          };
        }

        const payload = JSON.stringify(payloadObj);
        const apiReq = https.request(
          `https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=${encodeURIComponent(apiKey)}`,
          { method: 'POST', headers: { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) } },
          (apiRes) => {
            let apiData = '';
            apiRes.on('data', (d) => { apiData += d; });
            apiRes.on('end', () => {
              try {
                const jsonRes = JSON.parse(apiData || '{}');
                if (apiRes.statusCode >= 400) {
                  res.writeHead(apiRes.statusCode, { 'Content-Type': 'application/json; charset=utf-8' });
                  res.end(JSON.stringify({ error: jsonRes.error?.message || `Gemini HTTP ${apiRes.statusCode}` }));
                  return;
                }
                const parts = jsonRes.candidates?.[0]?.content?.parts || [];
                const textOut = parts.map((p) => p.text || '').join('').trim();
                if (!textOut) {
                  res.writeHead(422, { 'Content-Type': 'application/json; charset=utf-8' });
                  res.end(JSON.stringify({ error: lang === 'ar' ? 'لم يتم العثور على نتيجة.' : 'Empty model output.' }));
                  return;
                }
                res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
                res.end(JSON.stringify({ text: textOut, model: 'gemini-3.5-flash' }));
              } catch (err) {
                res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
                res.end(JSON.stringify({ error: err.message }));
              }
            });
          }
        );
        apiReq.on('error', (err) => {
          res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
          res.end(JSON.stringify({ error: err.message }));
        });
        apiReq.write(payload);
        apiReq.end();
      } catch (e) {
        res.writeHead(400, { 'Content-Type': 'application/json; charset=utf-8' });
        res.end(JSON.stringify({ error: e.message }));
      }
    });
    return;
  }

  // Text-to-Speech audio streaming proxy for reliable Arabic reading
  if (reqUrl.startsWith('/api/tts') || reqUrl.startsWith('/tts')) {
    try {
      const parsed = new URL(reqUrl, 'http://localhost');
      const text = parsed.searchParams.get('text') || parsed.searchParams.get('q') || 'مرحبا';
      const lang = parsed.searchParams.get('lang') || 'ar';
      const cleanText = text.substring(0, 500);
      const googleTtsUrl = `https://translate.google.com/translate_tts?ie=UTF-8&tl=${encodeURIComponent(lang)}&client=tw-ob&q=${encodeURIComponent(cleanText)}`;
      
      https.get(googleTtsUrl, {
        headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)' }
      }, (ttsRes) => {
        res.writeHead(ttsRes.statusCode || 200, {
          'Content-Type': 'audio/mpeg',
          'Cache-Control': 'public, max-age=86400',
          'Access-Control-Allow-Origin': '*'
        });
        ttsRes.pipe(res);
      }).on('error', (err) => {
        res.writeHead(500, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: err.message }));
      });
    } catch (e) {
      res.writeHead(500, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: e.message }));
    }
    return;
  }
  if (reqUrl.startsWith('/slides_en') || reqUrl.startsWith('/slides-en') || reqUrl === '/presentation/en' || reqUrl === '/slides?lang=en') {
    const slidesPath = path.join(__dirname, 'slides_en.html');
    if (fs.existsSync(slidesPath)) {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      fs.createReadStream(slidesPath).pipe(res);
      return;
    }
  }
  if (reqUrl === '/slides' || reqUrl.startsWith('/slides?') || reqUrl === '/presentation' || reqUrl === '/slides.html') {
    const isEnglish = reqUrl.includes('lang=en');
    const targetFile = isEnglish ? 'slides_en.html' : 'slides.html';
    const slidesPath = path.join(__dirname, targetFile);
    if (fs.existsSync(slidesPath)) {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      fs.createReadStream(slidesPath).pipe(res);
      return;
    }
  }
  if (reqUrl === '/en.json') {
    const jsonPath = path.join(__dirname, 'en.json');
    if (fs.existsSync(jsonPath)) {
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      fs.createReadStream(jsonPath).pipe(res);
      return;
    }
  }
  if (req.url === '/promo_banner.jpg' || req.url === '/promo.jpg' || req.url === '/ad.jpg') {
    const imgPath = path.join(__dirname, 'promo_banner.jpg');
    if (fs.existsSync(imgPath)) {
      const stat = fs.statSync(imgPath);
      res.writeHead(200, {
        'Content-Type': 'image/jpeg',
        'Content-Length': stat.size,
        'Cache-Control': 'public, max-age=86400'
      });
      fs.createReadStream(imgPath).pipe(res);
      return;
    }
  }
  const staticIcons = {
    '/favicon.ico': { file: 'favicon.ico', type: 'image/x-icon' },
    '/favicon.png': { file: 'favicon.png', type: 'image/png' },
    '/favicon.svg': { file: 'favicon.svg', type: 'image/svg+xml' },
    '/favicon-192.png': { file: 'favicon-192.png', type: 'image/png' },
    '/favicon-512.png': { file: 'favicon-512.png', type: 'image/png' },
    '/favicon-1500w.png': { file: 'favicon-1500w.png', type: 'image/png' },
    '/logo.png': { file: 'logo.png', type: 'image/png' },
    '/logo.svg': { file: 'logo.svg', type: 'image/svg+xml' }
  };
  if (staticIcons[req.url]) {
    const assetPath = path.join(__dirname, staticIcons[req.url].file);
    if (fs.existsSync(assetPath)) {
      const stat = fs.statSync(assetPath);
      res.writeHead(200, {
        'Content-Type': staticIcons[req.url].type,
        'Content-Length': stat.size,
        'Cache-Control': 'public, max-age=86400'
      });
      fs.createReadStream(assetPath).pipe(res);
      return;
    }
  }
  if (req.url === '/evaluation_dataset.pdf' || req.url === '/dataset.pdf' || req.url === '/download/evaluation_dataset.pdf' || req.url === '/evaluation_dataset_en.pdf') {
    const pdfPath = path.join(__dirname, 'evaluation_dataset.pdf');
    if (fs.existsSync(pdfPath)) {
      const stat = fs.statSync(pdfPath);
      res.writeHead(200, {
        'Content-Type': 'application/pdf',
        'Content-Length': stat.size,
        'Content-Disposition': 'inline; filename="NahwiFix_Evaluation_Dataset.pdf"'
      });
      fs.createReadStream(pdfPath).pipe(res);
      return;
    }
  }
  if (req.url === '/NahwiFix_Pitch_Deck.pdf' || req.url === '/pitch_deck.pdf' || req.url === '/pitch-deck.pdf' || req.url === '/download/NahwiFix_Pitch_Deck.pdf') {
    const pdfPath = path.join(__dirname, 'NahwiFix_Pitch_Deck.pdf');
    if (fs.existsSync(pdfPath)) {
      const stat = fs.statSync(pdfPath);
      res.writeHead(200, {
        'Content-Type': 'application/pdf',
        'Content-Length': stat.size,
        'Content-Disposition': 'inline; filename="NahwiFix_Pitch_Deck.pdf"'
      });
      fs.createReadStream(pdfPath).pipe(res);
      return;
    }
  }
  if (req.url === '/NahwiFix_Pitch_Deck.pptx' || req.url === '/pitch_deck.pptx' || req.url === '/pitch-deck.pptx' || req.url === '/download/NahwiFix_Pitch_Deck.pptx') {
    const pptxPath = path.join(__dirname, 'NahwiFix_Pitch_Deck.pptx');
    if (fs.existsSync(pptxPath)) {
      const stat = fs.statSync(pptxPath);
      res.writeHead(200, {
        'Content-Type': 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'Content-Length': stat.size,
        'Content-Disposition': 'attachment; filename="NahwiFix_Pitch_Deck.pptx"'
      });
      fs.createReadStream(pptxPath).pipe(res);
      return;
    }
  }

  // Serve index.html dynamically
  if (fs.existsSync(indexPath)) {
    res.writeHead(200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-cache, no-store, must-revalidate',
      'Pragma': 'no-cache',
      'Expires': '0'
    });
    fs.createReadStream(indexPath).pipe(res);
  } else {
    res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('404 Not Found');
  }
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`NahwiFix application server listening on port ${PORT}`);
});
