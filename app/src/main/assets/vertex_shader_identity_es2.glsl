#version 100
// ES 2 vertex shader: fullscreen quad, identity transform.
// Texture coordinates are derived from NDC so the quad covers the whole
// output frame and samples the full input texture.

attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
