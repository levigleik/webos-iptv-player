import { spawnSync } from 'node:child_process';
import { mkdir, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';

const directory = resolve(process.argv[2] || 'test-output/tauri-fixtures');
const profile = process.argv[3];
const duration = 24;
const video = 'testsrc2=size=640x360:rate=30';
const tone = frequency => `sine=frequency=${frequency}:sample_rate=48000`;

await mkdir(directory, { recursive: true });

function encode(args) {
  const result = spawnSync(process.env.FFMPEG || 'ffmpeg', [
    '-nostdin', '-hide_banner', '-loglevel', 'error', '-y', ...args,
  ], { cwd: directory, stdio: 'inherit' });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`Fixture encode failed (status ${result.status})`);
}

if (profile) {
  const [codec, rate] = profile.split('-');
  const encoders = {
    h264: ['libx264', 'yuv420p', 'high'],
    hevc: ['libx265', 'yuv420p', 'main'],
    hevc10: ['libx265', 'yuv420p10le', 'main10'],
  };
  const encoder = encoders[codec];
  if (!encoder || !['30', '60'].includes(rate) || profile !== `${codec}-${rate}`) {
    throw new Error('Choose h264, hevc or hevc10 with a -30 or -60 suffix.');
  }
  const [name, pixelFormat, codecProfile] = encoder;
  encode([
    '-f', 'lavfi', '-i', `testsrc2=size=3840x2160:rate=${rate}`,
    '-f', 'lavfi', '-i', tone(440), '-t', '612',
    '-c:v', name, '-pix_fmt', pixelFormat, '-profile:v', codecProfile,
    '-preset', 'fast', '-b:v', '35M', '-maxrate', '45M', '-bufsize', '70M',
    '-color_primaries', 'bt709', '-color_trc', 'bt709', '-colorspace', 'bt709',
    '-g', String(Number(rate) * 2), '-c:a', 'aac', '-movflags', '+faststart',
    `${profile}.mp4`,
  ]);
} else {
  const avInputs = ['-f', 'lavfi', '-i', video, '-f', 'lavfi', '-i', tone(440), '-t', String(duration)];
  const h264 = ['-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-preset', 'fast', '-g', '60', '-sc_threshold', '0'];
  const hls = name => [
    '-f', 'hls', '-hls_time', '2', '-hls_list_size', '0',
    '-hls_segment_filename', `${name}-%d.ts`, `${name}.m3u8`,
  ];
  encode(['-f', 'lavfi', '-i', video, '-t', String(duration),
    ...h264, ...hls('video')]);
  for (const [index, frequency] of [440, 660].entries()) {
    encode(['-f', 'lavfi', '-i', tone(frequency), '-t', String(duration),
      '-c:a', 'aac', ...hls(`audio-${index + 1}`)]);
    // AAC frames are slightly longer than the requested duration, so discard
    // any final encoder-padding segment when serving the cyclic playlist.
  }
  for (let index = 0; index < duration / 2; index += 1) {
    const timestamp = 126000 + index * 180000;
    await writeFile(resolve(directory, `text-${index}.vtt`), [
      'WEBVTT', `X-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:${timestamp}`, '',
      '00:00:00.100 --> 00:00:01.800', `Caption ${index + 1}`, '',
    ].join('\n'));
  }
  encode([...avInputs, ...h264, '-c:a', 'aac', '-movflags', '+faststart', 'direct.mp4']);
  encode([...avInputs, ...h264, '-b:v', '600k', '-c:a', 'aac',
    '-muxrate', '1200000', '-f', 'mpegts', 'live.ts']);
  encode([...avInputs,
    '-filter_complex', '[0:v]split=2[large][small];[small]scale=320:180[low]',
    '-map', '[large]', '-map', '[low]', '-map', '1:a',
    ...h264, '-b:v:0', '900k', '-b:v:1', '250k', '-c:a', 'aac',
    '-seg_duration', '2', '-adaptation_sets', 'id=0,streams=v id=1,streams=a',
    '-f', 'dash', 'dash.mpd']);
}
