#version 100
// ES 2 fragment shader: map the input video into a fixed output frame.
//
//   uMode 0.0 — CROP FILL: input scaled to fill the frame, overflow cropped.
//   uMode 1.0 — FIT: whole input visible, centered, black bars.
//   uMode 2.0 — BLUR: whole input visible, blurred darkened backdrop bars.
//
// The foreground video is always sampled sharp, with a mild unsharp mask
// (uSharpen) applied so the final upload stays crisp even after WhatsApp's
// re-encode. Only the backdrop is ever blurred.

precision mediump float;
varying vec2 vTexSamplingCoord;
uniform sampler2D uTexSampler;
uniform vec2 uInputSize;
uniform vec2 uOutputSize;
uniform float uMode;
uniform float uSharpen;

// Samples the foreground with a gentle unsharp mask (nearest 4-neighbour
// average as the blur estimate). Strength 0.3 keeps it subtle and halo-free.
vec4 sharpSample(vec2 uv, vec2 texel) {
  vec4 c = texture2D(uTexSampler, uv);
  if (uSharpen < 0.01) {
    return c;
  }
  vec4 n = (texture2D(uTexSampler, uv + vec2(-texel.x, 0.0)) +
            texture2D(uTexSampler, uv + vec2( texel.x, 0.0)) +
            texture2D(uTexSampler, uv + vec2(0.0, -texel.y)) +
            texture2D(uTexSampler, uv + vec2(0.0,  texel.y))) * 0.25;
  vec3 rgb = clamp(c.rgb + (c.rgb - n.rgb) * uSharpen, 0.0, 1.0);
  return vec4(rgb, c.a);
}

void main() {
  vec2 outCoord = vTexSamplingCoord * uOutputSize;
  vec2 texel = vec2(1.0) / uInputSize;

  if (uMode < 0.5) {
    // Crop to fill.
    float bgScale = max(uOutputSize.x / uInputSize.x, uOutputSize.y / uInputSize.y);
    vec2 bgSize = uInputSize * bgScale;
    vec2 bgOrigin = (uOutputSize - bgSize) * 0.5;
    vec2 uv = clamp((outCoord - bgOrigin) / bgSize, 0.0, 1.0);
    gl_FragColor = sharpSample(uv, texel);
    return;
  }

  // Fit: whole input visible, centered.
  float fgScale = min(uOutputSize.x / uInputSize.x, uOutputSize.y / uInputSize.y);
  vec2 fgSize = uInputSize * fgScale;
  vec2 fgOrigin = (uOutputSize - fgSize) * 0.5;

  if (outCoord.x >= fgOrigin.x && outCoord.y >= fgOrigin.y &&
      outCoord.x <= fgOrigin.x + fgSize.x && outCoord.y <= fgOrigin.y + fgSize.y) {
    vec2 uv = (outCoord - fgOrigin) / fgSize;
    gl_FragColor = sharpSample(uv, texel);
    return;
  }

  if (uMode < 1.5) {
    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
    return;
  }

  // Blurred, darkened backdrop for the bars.
  float bgScale = max(uOutputSize.x / uInputSize.x, uOutputSize.y / uInputSize.y);
  vec2 bgSize = uInputSize * bgScale;
  vec2 bgOrigin = (uOutputSize - bgSize) * 0.5;
  vec2 bgUv = (outCoord - bgOrigin) / bgSize;

  float radius = 0.03;
  vec2 stepUv = vec2(radius * uOutputSize.x / bgSize.x, radius * uOutputSize.y / bgSize.y);

  vec4 acc = vec4(0.0);
  for (int i = -2; i <= 2; i++) {
    for (int j = -2; j <= 2; j++) {
      vec2 sampleUv = bgUv + vec2(float(i) * stepUv.x, float(j) * stepUv.y);
      acc += texture2D(uTexSampler, clamp(sampleUv, 0.0, 1.0));
    }
  }
  vec4 blurred = acc / 25.0;
  gl_FragColor = vec4(blurred.rgb * 0.45, 1.0);
}
