// A short wooden impact followed by damped, inharmonic body resonances.
// Generate PCM once so repeated hits do not recreate an oscillator network.
export function synthesizeWoodblock(sampleRate, random = Math.random) {
  const samples = new Float32Array(Math.ceil(sampleRate * .32));
  const modes = [
    [565, .78, .048], [1193, .34, .029], [1817, .16, .018],
    [2789, .07, .010], [4211, .025, .006]
  ];
  let lowNoise = 0, peak = 0;
  for (let i = 0; i < samples.length; i++) {
    const t = i / sampleRate;
    const attack = 1 - Math.exp(-t / .00065);
    let body = 0;
    for (const [frequency, amplitude, decay] of modes) {
      body += amplitude * Math.sin(2 * Math.PI * frequency * t) * Math.exp(-t / decay);
    }
    const noise = random() * 2 - 1;
    lowNoise += (noise - lowNoise) * (1 - Math.exp(-2 * Math.PI * 1800 / sampleRate));
    const contact = (noise - lowNoise) * .18 * Math.exp(-t / .0025);
    const fade = Math.min(1, (samples.length - 1 - i) / (sampleRate * .012));
    samples[i] = (body + contact) * attack * fade;
    peak = Math.max(peak, Math.abs(samples[i]));
  }
  if (peak > 0) for (let i = 0; i < samples.length; i++) samples[i] *= .85 / peak;
  return samples;
}

// A bronze temple bell: inharmonic partials over a long, even decay.
export function synthesizeBell(sampleRate, frequency, random = Math.random) {
  const samples = new Float32Array(Math.ceil(sampleRate * 6));
  const ratios = [1, 2.02, 2.76, 4.07, 5.43, 6.8];
  const amps = [.42, .26, .19, .12, .08, .055];
  const decays = [2.3, 1.8, 1.35, 1.0, .75, .58];
  let peak = 0;
  for (let i = 0; i < samples.length; i++) {
    const t = i / sampleRate;
    let body = 0;
    for (let k = 0; k < ratios.length; k++) {
      body += amps[k] * Math.sin(2 * Math.PI * frequency * ratios[k] * t) * Math.exp(-t / decays[k]);
    }
    // 撞上去的那一下
    const strike = t < .012 ? (random() * 2 - 1) * .35 * (1 - t / .012) : 0;
    const fade = Math.min(1, (samples.length - 1 - i) / (sampleRate * .5));
    samples[i] = (body + strike) * fade;
    peak = Math.max(peak, Math.abs(samples[i]));
  }
  if (peak > 0) for (let i = 0; i < samples.length; i++) samples[i] *= .8 / peak;
  return samples;
}

// Plucked strings: a filtered excitation circulates through a damped delay line.
export function synthesizeString(sampleRate, frequency, instrument, random = Math.random) {
  const qin = instrument === 'guqin';
  const duration = qin ? 4.2 : 3.0;
  const samples = new Float32Array(Math.ceil(sampleRate * duration));
  const length = Math.max(4, Math.round(sampleRate / frequency - .5));
  const excitation = new Float32Array(length), string = new Float32Array(length);
  let noise = 0;
  for (let i = 0; i < length; i++) {
    noise += (random() * 2 - 1 - noise) * (qin ? .44 : .80);
    excitation[i] = noise;
  }
  const pick = Math.max(1, Math.round(length * (qin ? .24 : .16)));
  for (let i = 0; i < length; i++) {
    const position = i / length, point = pick / length;
    const displacement = position < point ? position / point : (1 - position) / (1 - point);
    string[i] = (displacement * 2 - 1) * (qin ? .7 : .52)
      + (excitation[i] - excitation[(i + pick) % length]) * (qin ? .32 : .55);
  }
  // 时间常数就是那个系数：越小，弦收得越快，越"清"
  const feedback = Math.exp(-1 / (frequency * (qin ? .72 : .50)));
  const dc = Math.exp(-2 * Math.PI * 18 / sampleRate);
  let index = 0, previous = 0, filtered = 0, peak = 0;
  for (let i = 0; i < samples.length; i++) {
    const next = (index + 1) % length, value = string[index];
    string[index] = (value + string[next]) * .5 * feedback;
    index = next;
    filtered = value - previous + dc * filtered;previous = value;
    let attack = Math.min(1, i / (sampleRate * (qin ? .003 : .0015)));
    attack = attack * attack * (3 - 2 * attack);
    const release = Math.min(1, (samples.length - 1 - i) / (sampleRate * .2));
    samples[i] = filtered * attack * release;
    peak = Math.max(peak, Math.abs(samples[i]));
  }
  if (peak > 0) for (let i = 0; i < samples.length; i++) samples[i] *= .78 / peak;
  return samples;
}

// Quiet call-and-response phrases, with time for each string to fade away.
export function createMusicPhrase(index = 0, random = Math.random) {
  // 不再往低处沉：古琴走中高把位，古筝走 D5 一带，句子往上扬再落回
  const qinPatterns = [[0,7,12,7],[5,12,9,7],[12,7,5,0],[-5,0,7,12]];
  const zhengPatterns = [[2,3,4,3,2,1],[0,2,3,4,3,2],[1,2,3,2,1,0],[0,1,2,4,3,2]];
  const pentatonic = [0,2,4,7,9], phase = index % 4;
  const events = [];
  const add = (at, semitone, instrument, volume) => events.push({
    at:Math.max(0,at + (at ? (random() - .5) * .3 : 0)), instrument,
    frequency:(instrument === 'guzheng' ? 293.664768 : 146.832384) * 2 ** (semitone / 12),
    volume:volume * (.85 + random() * .25),
    pan:instrument === 'bell' ? 0 : instrument === 'guqin' ? -.2 : .22
  });
  // 一声暮钟：E3，比原先高一个四度，也短得多
  add(0, 2, 'bell', .052);

  // 古琴：四声，间隔松开，每声都带走一段余韵
  [0, 6.2, 12.4, 19.0].forEach((at,i)=>add(at,qinPatterns[phase][i],'guqin',.125));

  // 古筝：六粒，像水珠落下来，不连成线
  [2.6, 4.8, 8.1, 10.3, 14.2, 16.4].forEach((at,i)=>add(at,zhengPatterns[phase][i],'guzheng',.072));

  // 泛音：高两个八度的一两点，极轻，只负责"空"
  add(9.6, 24, 'guqin', .040);
  if (phase % 2 === 0) add(21.5, 19, 'guqin', .032);
  return {duration:32 + random() * 2, events:events.sort((a,b)=>a.at-b.at)};
}

// Stereo early reflections and a soft, darkening diffuse tail. No room recording.
export function synthesizeRoom(sampleRate, random = Math.random) {
  const length = Math.ceil(sampleRate * 2.9);
  return [0,1].map(channel=> {
    const samples = new Float32Array(length);
    let low = 0;
    for (let i = 0; i < length; i++) {
      const t = i / sampleRate;
      low += (random() * 2 - 1 - low) * (.62 / (1 + t * 1.6));
      samples[i] = low * .012 * Math.exp(-t * 2.8) * Math.min(1,t / .02)
        * Math.min(1,(length - 1 - i) / (sampleRate * .12));
    }
    [.029,.047,.073,.109].forEach((delay,i)=> {
      samples[Math.round((delay + channel * (.004 + i * .0017)) * sampleRate)] += [.34,.23,.14,.08][i];
    });
    return samples;
  });
}

// AudioContext is created only by an explicit gesture.
export function createAudio() {
  let context, master, timer, active = false, sound = true, music = false;
  let woodblockBuffer, musicInput, musicOutput, nextPhraseAt = 0, phraseIndex = 0, queue = [];
  const impacts = new Set(), strings = new Set(), stringBuffers = new Map();
  function bufferFrom(channels) {
    const buffer = context.createBuffer(channels.length, channels[0].length, context.sampleRate);
    channels.forEach((samples,i)=>buffer.copyToChannel(samples,i));
    return buffer;
  }
  function setupMusic() {
    if (musicInput) return;
    musicInput = context.createGain();musicOutput = context.createGain();musicOutput.gain.value = 0;
    const dry = context.createGain(), wet = context.createGain(), room = context.createConvolver();
    dry.gain.value = .72;wet.gain.value = .48;
    room.normalize = false;room.buffer = bufferFrom(synthesizeRoom(context.sampleRate));
    musicInput.connect(dry);dry.connect(musicOutput);
    musicInput.connect(room);room.connect(wet);wet.connect(musicOutput);musicOutput.connect(master);
  }
  function playString(event) {
    const key = `${event.instrument}:${event.frequency}`;
    let buffer = stringBuffers.get(key);
    if (!buffer) {
      const samples = event.instrument === 'bell'
        ? synthesizeBell(context.sampleRate, event.frequency)
        : synthesizeString(context.sampleRate, event.frequency, event.instrument);
      buffer = bufferFrom([samples]);
      if (stringBuffers.size >= 24) stringBuffers.delete(stringBuffers.keys().next().value);
      stringBuffers.set(key,buffer);
    }
    // A few concurrent decays are enough; never accumulate voices after a stall.
    if (strings.size >= 12) return;
    const source = context.createBufferSource(), gain = context.createGain(), pan = context.createStereoPanner();
    source.buffer = buffer;source.playbackRate.value = .998 + Math.random() * .004;
    gain.gain.value = event.volume;pan.pan.value = event.pan;
    source.connect(gain);gain.connect(pan);pan.connect(musicInput);strings.add(source);
    source.onended = () => {strings.delete(source);source.disconnect();gain.disconnect();pan.disconnect();};
    source.start(Math.max(context.currentTime + .01,event.at));
  }
  function scheduleMusic() {
    if (!active || !music || document.hidden || context.state !== 'running') {refresh();return;}
    const now = context.currentTime;
    if (nextPhraseAt < now - 1) {queue = [];nextPhraseAt = now + .08;}
    if (!queue.length) {
      const phrase = createMusicPhrase(phraseIndex++);
      queue = phrase.events.map(event=>({...event,at:event.at+nextPhraseAt}));
      nextPhraseAt += phrase.duration;
    }
    while (queue.length && queue[0].at <= now + .6) {
      const event = queue.shift();
      if (event.at >= now - .15) playString(event);
    }
  }
  function refresh() {
    if (!context) return;
    master.gain.setTargetAtTime(active ? .55 : .0001,context.currentTime,.15);
    const playing = active && music && !document.hidden && context.state === 'running';
    if (playing) {
      setupMusic();musicOutput.gain.setTargetAtTime(1.3,context.currentTime,.3);
      if (timer === undefined) {
        nextPhraseAt = context.currentTime + .08;queue = [];
        timer = setInterval(scheduleMusic,200);scheduleMusic();
      }
    } else {
      clearInterval(timer);timer = undefined;queue = [];
      if (musicOutput) musicOutput.gain.setTargetAtTime(0,context.currentTime,.12);
      // Give the output fade time to settle before releasing active strings.
      for (const source of strings) source.stop(context.currentTime + .5);
      strings.clear();
    }
  }
  return {
    unlock() {
      const Audio = window.AudioContext || window.webkitAudioContext;
      if (!Audio) return;
      try {
        if (!context) {context = new Audio();master = context.createGain();master.gain.value = .55;master.connect(context.destination);}
        if (context.state === 'suspended') context.resume().then(refresh).catch(() => {});
        else if (timer === undefined) refresh();
      } catch { /* The journey remains usable without audio hardware. */ }
    },
    setPreferences(preferences) {
      sound = Boolean(preferences?.sound);
      const next = Boolean(preferences?.music);
      if (next !== music) {music = next;refresh();}
    },
    setActive(value) {const next = Boolean(value);if (next === active) return;active = next;refresh();},
    hit(manual = false) {
      if (!sound || document.hidden) return;
      if (manual) this.unlock();
      if (!context || (!manual && context.state !== 'running')) return;
      if (!woodblockBuffer) {
        const samples = synthesizeWoodblock(context.sampleRate);
        woodblockBuffer = context.createBuffer(1, samples.length, context.sampleRate);
        woodblockBuffer.copyToChannel(samples, 0);
      }
      // The 460 ms mallet animation makes contact 18% of the way through.
      const at = context.currentTime + .083;
      while (impacts.size >= 4) {
        const oldest = impacts.values().next().value;
        impacts.delete(oldest);oldest.stop();
      }
      const source = context.createBufferSource(), gain = context.createGain();
      source.buffer = woodblockBuffer;source.playbackRate.value = .99 + Math.random() * .02;
      gain.gain.value = .28;
      source.connect(gain);gain.connect(context.destination);impacts.add(source);source.start(at);
      source.onended = () => {impacts.delete(source);source.disconnect();gain.disconnect();};
    }
  };
}
