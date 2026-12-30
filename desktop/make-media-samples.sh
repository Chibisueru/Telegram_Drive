#!/usr/bin/env bash
# Makes short test files in every format the built-in players should handle (needs ffmpeg).
# Used by MediaEngineTest and the CI self-test:  desktop/make-media-samples.sh [out-dir]
set -euo pipefail
font="$(cd "$(dirname "$0")" && pwd)/src/test/resources/blocks.ttf"
out="${1:-$(dirname "$0")/build/media-samples}"
mkdir -p "$out" && out="$(cd "$out" && pwd)" && cd "$out"
q=(-loglevel error -y)
ffmpeg "${q[@]}" -f lavfi -i "testsrc=size=300x300:rate=1:duration=1" -frames:v 1 cover.png
tone=(-f lavfi -i "sine=frequency=440:duration=6")
ffmpeg "${q[@]}" "${tone[@]}" -i cover.png -map 0:a -map 1:v -c:a libmp3lame -c:v mjpeg -disposition:v attached_pic \
  -metadata title="Tone MP3" -metadata artist="Test Artist" -metadata album="Test Album" tone.mp3
ffmpeg "${q[@]}" "${tone[@]}" -i cover.png -map 0:a -map 1:v -c:a flac -c:v png -disposition:v attached_pic \
  -metadata title="Tone FLAC" -metadata artist="Test Artist" -metadata album="Test Album" tone.flac
ffmpeg "${q[@]}" "${tone[@]}" -c:a libopus -metadata title="Tone Opus" -metadata artist="Test Artist" tone.opus
ffmpeg "${q[@]}" "${tone[@]}" -c:a libvorbis -metadata title="Tone Vorbis" tone.ogg
ffmpeg "${q[@]}" "${tone[@]}" -c:a aac -metadata title="Tone AAC" tone.m4a
ffmpeg "${q[@]}" "${tone[@]}" tone.wav
video=(-f lavfi -i "testsrc2=size=640x360:rate=30:duration=6" -f lavfi -i "sine=frequency=330:duration=6")
ffmpeg "${q[@]}" "${video[@]}" -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest video.mp4
ffmpeg "${q[@]}" "${video[@]}" -c:v libvpx-vp9 -b:v 500k -c:a libopus -shortest video.webm
ffmpeg "${q[@]}" -i video.mp4 -c copy video.mkv
# A minute long, for the player-key test: it mustn't end while a slow machine runs it.
ffmpeg "${q[@]}" -f lavfi -i "testsrc2=size=320x180:rate=15:duration=60" -f lavfi -i "sine=frequency=330:duration=60" -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest long.mp4
# Two audio tracks and a default subtitle track; the same subtitles as a separate file.
printf '1\n00:00:00,500 --> 00:00:03,000\nHello <i>first</i> line\n\n2\n00:00:03,500 --> 00:00:09,000\nSecond line\n' > subs.srt
ffmpeg "${q[@]}" "${video[@]}" -f lavfi -i "sine=frequency=880:duration=6" -i subs.srt -map 0:v -map 1:a -map 2:a -map 3:s \
  -c:v libx264 -pix_fmt yuv420p -c:a aac -c:s srt -metadata:s:a:0 language=eng -metadata:s:a:1 language=jpn \
  -metadata:s:a:1 title=Commentary -metadata:s:s:0 language=eng -disposition:s:0 default -shortest tracks.mkv
# A phone-style portrait video: landscape pixels with a rotation tag.
ffmpeg "${q[@]}" -display_rotation 90 -i video.mp4 -c copy rotated.mp4 || echo "rotated.mp4 skipped (needs ffmpeg 7 or newer)"
# Styled subtitles in a font the video brings along (every letter a solid block): placed, animated
# and plain ones. The same as a separate file, and the same video without the font.
cat > styled.ass <<'EOF'
[Script Info]
ScriptType: v4.00+
PlayResX: 640
PlayResY: 360

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Sign,TgDrive Test Blocks,60,&H000000FF,&H00FF0000,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,0,0,7,0,0,0,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:00.00,0:00:02.00,Sign,,0,0,0,,{\pos(100,50)}ABCD
Dialogue: 0,0:00:02.50,0:00:04.50,Sign,,0,0,0,,{\move(0,200,400,200)}ABCD
EOF
black=(-f lavfi -i "color=black:size=640x360:rate=30:duration=6" -f lavfi -i "sine=frequency=330:duration=6" -i styled.ass -c:v libx264 -pix_fmt yuv420p -c:a aac -c:s copy -disposition:s:0 default)
ffmpeg "${q[@]}" "${black[@]}" -attach "$font" -metadata:s:t mimetype=font/ttf styled.mkv
ffmpeg "${q[@]}" "${black[@]}" styled-nofont.mkv
ls "$out"
