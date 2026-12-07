import {defineConfig} from 'vite';
export default defineConfig({
  base: './',
  resolve: {conditions: ['onnxruntime-web-use-extern-wasm','module','browser','development|production']},
  worker: {format:'es'}
});
