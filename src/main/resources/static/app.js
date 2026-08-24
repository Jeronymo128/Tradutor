const $ = (selector) => document.querySelector(selector);
const $$ = (selector) => [...document.querySelectorAll(selector)];

const state = {
  languages: [],
  status: null,
  displayStream: null,
  audioContext: null,
  worklet: null,
  socket: null,
  collecting: [],
  collectedSamples: 0,
  silenceSamples: 0,
  speechStarted: false,
  sourceSampleRate: 48000,
  processing: false,
  segmentQueue: [],
  capturing: false
};

document.addEventListener('DOMContentLoaded', initialize);

async function initialize() {
  bindInterface();
  updateCharacterCount();
  await Promise.all([loadLanguages(), refreshStatus()]);
}

function bindInterface() {
  $$('.mode-tab').forEach(button => button.addEventListener('click', () => showPanel(button)));
  $('#translateButton').addEventListener('click', translateText);
  $('#swapLanguages').addEventListener('click', swapLanguages);
  $('#copyTranslation').addEventListener('click', copyTranslation);
  $('#sourceText').addEventListener('input', updateCharacterCount);
  $('#startCapture').addEventListener('click', startCapture);
  $('#stopCapture').addEventListener('click', stopCapture);
  $('#clearHistory').addEventListener('click', clearHistory);
  document.addEventListener('keydown', event => {
    if (event.ctrlKey && event.key === 'Enter' && $('#textPanel').classList.contains('active')) translateText();
  });
}

async function loadLanguages() {
  try {
    state.languages = await fetchJson('/api/languages');
    ['sourceLanguage', 'targetLanguage', 'liveSourceLanguage', 'liveTargetLanguage'].forEach(id => {
      const select = $('#' + id);
      select.innerHTML = state.languages.map(language =>
        `<option value="${escapeHtml(language.code)}">${escapeHtml(language.label)}</option>`).join('');
    });
    $('#sourceLanguage').value = 'ko';
    $('#targetLanguage').value = 'pt-BR';
    $('#liveSourceLanguage').value = 'ko';
    $('#liveTargetLanguage').value = 'pt-BR';
  } catch (error) {
    showToast('Não foi possível carregar os idiomas: ' + error.message);
  }
}

async function refreshStatus() {
  try {
    state.status = await fetchJson('/api/status');
    const ready = state.status.ollamaReady && state.status.whisperReady;
    $('#systemPill').dataset.state = ready ? 'ready' : 'error';
    $('#systemLabel').textContent = ready ? 'Sistema local pronto' : state.status.message;
    updateCheck('#ollamaCheck', state.status.ollamaReady);
    updateCheck('#whisperCheck', state.status.whisperReady);
    $('#ollamaDetail').textContent = state.status.ollamaReady
      ? `${state.status.ollamaModel} disponível` : 'Abra o Ollama para traduzir';
    $('#whisperDetail').textContent = state.status.whisperReady
      ? `${state.status.whisperModel} disponível` : 'Execute o instalador local';
    $('#startCapture').disabled = !ready;
  } catch (error) {
    $('#systemPill').dataset.state = 'error';
    $('#systemLabel').textContent = 'Backend indisponível';
    $('#startCapture').disabled = true;
  }
}

function updateCheck(selector, ready) {
  const element = $(selector);
  element.textContent = ready ? '✓' : '!';
  element.className = 'check ' + (ready ? 'ok' : 'fail');
}

function showPanel(button) {
  $$('.mode-tab').forEach(tab => {
    const selected = tab === button;
    tab.classList.toggle('active', selected);
    tab.setAttribute('aria-selected', String(selected));
  });
  $$('.panel').forEach(panel => {
    const selected = panel.id === button.dataset.panel;
    panel.classList.toggle('active', selected);
    panel.hidden = !selected;
  });
  if (button.dataset.panel === 'livePanel') refreshStatus();
}

async function translateText() {
  const text = $('#sourceText').value.trim();
  if (!text) return setTextStatus('Digite um texto antes de traduzir.', true);
  if ($('#sourceLanguage').value === $('#targetLanguage').value) return setTextStatus('Escolha idiomas diferentes.', true);

  const button = $('#translateButton');
  button.disabled = true;
  button.querySelector('span').textContent = 'Traduzindo…';
  setTextStatus('O modelo local está interpretando o contexto…');
  try {
    const result = await fetchJson('/api/translations', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({
        text,
        sourceLanguage: $('#sourceLanguage').value,
        targetLanguage: $('#targetLanguage').value,
        context: $('#contextText').value.trim(),
        glossary: parseGlossary($('#glossaryText').value)
      })
    });
    $('#translatedText').textContent = result.translatedText;
    $('#translationMeta').textContent = `${result.model} · ${(result.elapsedMillis / 1000).toFixed(1)}s`;
    setTextStatus('Tradução concluída localmente.');
  } catch (error) {
    setTextStatus(error.message, true);
    showToast(error.message);
  } finally {
    button.disabled = false;
    button.querySelector('span').textContent = 'Traduzir agora';
  }
}

function swapLanguages() {
  const source = $('#sourceLanguage').value;
  $('#sourceLanguage').value = $('#targetLanguage').value;
  $('#targetLanguage').value = source;
  const result = $('#translatedText').textContent;
  if (result && !$('#translatedText .placeholder')) {
    $('#sourceText').value = result;
    $('#translatedText').innerHTML = '<span class="placeholder">A tradução aparecerá aqui.</span>';
    updateCharacterCount();
  }
}

async function copyTranslation() {
  if ($('#translatedText .placeholder')) return showToast('Ainda não há tradução para copiar.');
  await navigator.clipboard.writeText($('#translatedText').textContent);
  showToast('Tradução copiada.');
}

function updateCharacterCount() {
  $('#characterCount').textContent = `${$('#sourceText').value.length.toLocaleString('pt-BR')} / 20.000`;
}

function setTextStatus(message, error = false) {
  $('#textStatus').textContent = message;
  $('#textStatus').style.color = error ? '#b84f3c' : '';
}

async function startCapture() {
  if (!state.status?.ollamaReady || !state.status?.whisperReady) {
    await refreshStatus();
    return showToast('Instale e inicie os modelos locais antes de capturar áudio.');
  }
  try {
    state.displayStream = await navigator.mediaDevices.getDisplayMedia({
      video: true,
      audio: {suppressLocalAudioPlayback: false},
      systemAudio: 'include',
      selfBrowserSurface: 'exclude'
    });
    if (!state.displayStream.getAudioTracks().length) {
      state.displayStream.getTracks().forEach(track => track.stop());
      throw new Error('A fonte escolhida não compartilhou áudio. Marque “Compartilhar áudio” e tente novamente.');
    }
    await connectLiveSocket();
    await beginAudioProcessing();
    state.capturing = true;
    state.displayStream.getTracks().forEach(track => track.addEventListener('ended', stopCapture));
    $('#startCapture').hidden = true;
    $('#stopCapture').hidden = false;
    setLiveIndicator('Ouvindo…', true);
    showToast('Captura iniciada. Reproduza o vídeo normalmente.');
  } catch (error) {
    await releaseCapture();
    showToast(error.name === 'NotAllowedError' ? 'Compartilhamento cancelado.' : error.message);
  }
}

async function connectLiveSocket() {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
  const socket = new WebSocket(`${scheme}://${location.host}/ws/live`);
  socket.binaryType = 'arraybuffer';
  state.socket = socket;
  await new Promise((resolve, reject) => {
    socket.addEventListener('open', resolve, {once: true});
    socket.addEventListener('error', () => reject(new Error('Não foi possível abrir o canal de legendas.')), {once: true});
  });
  socket.addEventListener('message', handleLiveMessage);
  socket.addEventListener('close', () => {
    if (state.capturing) {
      setLiveIndicator('Conexão encerrada', false);
      showToast('O canal de legendas foi encerrado.');
    }
  });
  socket.send(JSON.stringify({
    sourceLanguage: $('#liveSourceLanguage').value,
    targetLanguage: $('#liveTargetLanguage').value,
    context: $('#contextText').value.trim(),
    glossary: parseGlossary($('#glossaryText').value)
  }));
}

async function beginAudioProcessing() {
  const AudioContextClass = window.AudioContext || window.webkitAudioContext;
  state.audioContext = new AudioContextClass();
  state.sourceSampleRate = state.audioContext.sampleRate;
  await state.audioContext.audioWorklet.addModule('/audio-capture-worklet.js');
  const source = state.audioContext.createMediaStreamSource(state.displayStream);
  state.worklet = new AudioWorkletNode(state.audioContext, 'audio-capture-processor');
  const silentGain = state.audioContext.createGain();
  silentGain.gain.value = 0;
  source.connect(state.worklet).connect(silentGain).connect(state.audioContext.destination);
  state.worklet.port.onmessage = event => consumeAudioBlock(new Float32Array(event.data));
}

function consumeAudioBlock(samples) {
  if (!state.capturing) return;
  let power = 0;
  for (let i = 0; i < samples.length; i++) power += samples[i] * samples[i];
  const rms = Math.sqrt(power / samples.length);
  const threshold = 0.009;

  if (!state.speechStarted && rms < threshold) return;
  if (!state.speechStarted) state.speechStarted = true;
  state.collecting.push(samples);
  state.collectedSamples += samples.length;
  state.silenceSamples = rms < threshold ? state.silenceSamples + samples.length : 0;

  const duration = state.collectedSamples / state.sourceSampleRate;
  const silence = state.silenceSamples / state.sourceSampleRate;
  if ((duration >= 1.1 && silence >= .7) || duration >= 7) flushAudioSegment();
}

function flushAudioSegment() {
  if (!state.collectedSamples) return;
  const merged = new Float32Array(state.collectedSamples);
  let offset = 0;
  state.collecting.forEach(chunk => { merged.set(chunk, offset); offset += chunk.length; });
  state.collecting = [];
  state.collectedSamples = 0;
  state.silenceSamples = 0;
  state.speechStarted = false;

  const downsampled = downsample(merged, state.sourceSampleRate, 16000);
  if (downsampled.byteLength >= 16000) {
    state.segmentQueue.push(downsampled);
    sendNextSegment();
  }
}

function downsample(input, inputRate, outputRate) {
  const ratio = inputRate / outputRate;
  const length = Math.floor(input.length / ratio);
  const output = new Int16Array(length);
  for (let index = 0; index < length; index++) {
    const start = Math.floor(index * ratio);
    const end = Math.min(input.length, Math.floor((index + 1) * ratio));
    let sum = 0;
    for (let position = start; position < end; position++) sum += input[position];
    const sample = Math.max(-1, Math.min(1, sum / Math.max(1, end - start)));
    output[index] = sample < 0 ? sample * 0x8000 : sample * 0x7fff;
  }
  return output.buffer;
}

function sendNextSegment() {
  if (state.processing || !state.segmentQueue.length || state.socket?.readyState !== WebSocket.OPEN) return;
  state.processing = true;
  state.socket.send(state.segmentQueue.shift());
}

function handleLiveMessage(event) {
  const message = JSON.parse(event.data);
  switch (message.type) {
    case 'processing':
      setLiveIndicator('Entendendo a fala…', true);
      break;
    case 'transcript':
      if ($('#liveTranslation').textContent !== 'Traduzindo contexto…') {
        addHistory($('#liveOriginal').textContent, $('#liveTranslation').textContent);
      }
      $('#liveOriginal').textContent = message.sourceText;
      $('#liveTranslation').textContent = 'Traduzindo contexto…';
      break;
    case 'caption':
      $('#liveOriginal').textContent = message.sourceText;
      $('#liveTranslation').textContent = message.translatedText;
      break;
    case 'error':
      showToast(message.message);
      setLiveIndicator('Falha no segmento', false);
      break;
    case 'ready':
      state.processing = false;
      setLiveIndicator(state.capturing ? 'Ouvindo…' : 'Finalizado', state.capturing);
      sendNextSegment();
      if (!state.capturing && !state.segmentQueue.length) state.socket?.close();
      break;
  }
}

async function stopCapture() {
  if (!state.capturing && !state.displayStream) return;
  state.capturing = false;
  flushAudioSegment();
  await releaseCapture(false);
  $('#startCapture').hidden = false;
  $('#stopCapture').hidden = true;
  setLiveIndicator('Finalizando…', false);
  if (!state.processing && !state.segmentQueue.length) state.socket?.close();
}

async function releaseCapture(closeSocket = true) {
  state.displayStream?.getTracks().forEach(track => track.stop());
  state.worklet?.disconnect();
  if (state.audioContext && state.audioContext.state !== 'closed') await state.audioContext.close();
  if (closeSocket) state.socket?.close();
  state.displayStream = null;
  state.audioContext = null;
  state.worklet = null;
  state.collecting = [];
  state.collectedSamples = 0;
  state.silenceSamples = 0;
  state.speechStarted = false;
  if (closeSocket) {
    state.processing = false;
    state.segmentQueue = [];
  }
}

function setLiveIndicator(label, listening) {
  $('#liveIndicator').lastChild.textContent = ' ' + label;
  $('#liveIndicator').classList.toggle('listening', listening);
}

function addHistory(original, translated) {
  if (!original || original.includes('aparecerá aqui') || !translated || translated.includes('surgirá logo')) return;
  const item = document.createElement('div');
  item.className = 'history-item';
  const source = document.createElement('span');
  const target = document.createElement('span');
  source.textContent = original;
  target.textContent = translated;
  item.append(source, target);
  $('#captionHistory').prepend(item);
}

function clearHistory() {
  $('#captionHistory').replaceChildren();
  $('#liveOriginal').textContent = 'A fala original aparecerá aqui.';
  $('#liveTranslation').textContent = 'E a tradução surgirá logo abaixo.';
}

function parseGlossary(value) {
  const glossary = {};
  value.split(/\r?\n/).forEach(line => {
    const separator = line.indexOf('=');
    if (separator > 0) {
      const key = line.slice(0, separator).trim();
      const translation = line.slice(separator + 1).trim();
      if (key && translation) glossary[key] = translation;
    }
  });
  return glossary;
}

async function fetchJson(url, options) {
  const response = await fetch(url, options);
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(payload.error || `Falha HTTP ${response.status}`);
  return payload;
}

function showToast(message) {
  const toast = $('#toast');
  toast.textContent = message;
  toast.classList.add('show');
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => toast.classList.remove('show'), 3500);
}

function escapeHtml(value) {
  return String(value).replace(/[&<>'"]/g, character => ({'&':'&amp;','<':'&lt;','>':'&gt;',"'":'&#39;','"':'&quot;'}[character]));
}
