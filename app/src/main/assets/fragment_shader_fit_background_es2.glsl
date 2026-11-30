#version 100
// ES 2 fragment shader: composite the input into a fixed output frame.
//
//  - Foreground: input scaled to FIT the output frame (whole video visible), sharp.
//  - Background: input scaled to FILL the output frame, 5x5 box-blurred and
//    darkened, shown only in the bars around the foreground.
//  - When uBlurEnabled == 0 the bars are solid black.

precision mediump float;
varying vec2 vTexSamplingCoord;
uniform sampler2D uTexSampler;
uniform vec2 uInputSize;
uniform vec2 uOutputSize;
uniform float uBlurEnabled;

void main() {
  vec2 outCoord = vTexSamplingCoord * uOutputSize;

  float fgScale = min(uOutputSize.x / uInputSize.x, uOutputSize.y / uInputSize.y);
  vec2 fgSize = uInputSize * fgScale;
  vec2 fgOrigin = (uOutputSize - fgSize) * 0.5;

  if (outCoord.x >= fgOrigin.x && outCoord.y >= fgOrigin.y &&
      outCoord.x <= fgOrigin.x + fgSize.x && outCoord.y <= fgOrigin.y + fgSize.y) {
    vec2 uv = (outCoord - fgOrigin) / fgSize;
    gl_FragColor = texture2D(uTexSampler, uv);
    return;
  }

  if (uBlurEnabled < 0.5) {
    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
    return;
  }

  float bgScale = max(uOutputSize.x / uInputSize.x, uOutputSize.y / uInputSize.y);
  vec2 bgSize = uInputSize * bgScale;
  vec2 bgOrigin = (uOutputSize - bgSize) * 0.5;
  vec2 bgUv = (outCoord - bgOrigin) / bgSize;

  // Blur radius as a fraction of the output frame, converted into input-uv steps.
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
