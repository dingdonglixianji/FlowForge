import { readFile, writeFile } from "node:fs/promises";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { resolve } from "node:path";
import assert from "node:assert/strict";
const dir = process.argv[2];
const scenes = JSON.parse(await readFile(resolve(dir, "scenes.json")));
assert.equal(scenes.length, 18);
const time = (n) =>
  "0:0" + Math.floor(n / 60) + ":" + String(n % 60).padStart(2, "0") + ".00";
const captions =
  `[Script Info]
ScriptType: v4.00+
PlayResX: 1440
PlayResY: 1000
[V4+ Styles]
Format: Name,Fontname,Fontsize,PrimaryColour,SecondaryColour,OutlineColour,BackColour,Bold,Italic,Underline,StrikeOut,ScaleX,ScaleY,Spacing,Angle,BorderStyle,Outline,Shadow,Alignment,MarginL,MarginR,MarginV,Encoding
Style: Main,Microsoft YaHei,31,&H00FFFFFF,&H00FFFFFF,&H00142844,&H00142844,0,0,0,0,100,100,0,0,1,0,0,2,20,20,23,1
[Events]
Format: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text
` +
  scenes
    .map(
      ({ caption }, i) =>
        "Dialogue: 0," +
        time(i * 10) +
        "," +
        time((i + 1) * 10) +
        ",Main,,0,0,0,," +
        String(i + 1).padStart(2, "0") +
        "   " +
        caption,
    )
    .join("\n");
await writeFile(resolve(dir, "captions.ass"), captions);
const output = resolve("../docs/FlowForge-M6.mp4");
const ff = spawn(
  process.env.FFMPEG || "ffmpeg",
  [
    "-hide_banner",
    "-loglevel",
    "error",
    "-y",
    "-f",
    "image2pipe",
    "-framerate",
    "12",
    "-vcodec",
    "mjpeg",
    "-i",
    "-",
    "-vf",
    "pad=1440:1000:0:0:color=0x11264a,ass=captions.ass,format=yuv420p",
    "-c:v",
    "libx264",
    "-threads",
    "4",
    "-preset",
    "veryfast",
    "-crf",
    "16",
    "-movflags",
    "+faststart",
    output,
  ],
  { cwd: dir, stdio: ["pipe", "inherit", "inherit"] },
);
const done = once(ff, "close");
for (const { frames } of scenes) {
  let index = -1,
    bytes;
  for (let i = 0; i < 120; i++) {
    const t = (frames.at(-1).at * i) / 119;
    let next = Math.max(index, 0);
    while (next + 1 < frames.length && frames[next + 1].at <= t) next++;
    if (next !== index) {
      bytes = await readFile(resolve(dir, frames[next].frame));
      index = next;
    }
    if (!ff.stdin.write(bytes)) await once(ff.stdin, "drain");
  }
}
ff.stdin.end();
assert.equal((await done)[0], 0);
console.log(output);
