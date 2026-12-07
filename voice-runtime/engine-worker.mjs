import {createTilawa} from '@tilawa/core/web';

let engine;
let current;
const storage = {get: async () => null, put: async () => {}, delete: async () => {}, keys: async () => []};

self.onmessage = async ({data: {id, action, args}}) => {
  try {
    let value;
    switch (action) {
      case 'load':
        engine = await createTilawa({assetBase: args[0], tier: args[1], threads: 1, storage});
        value = engine.model;
        break;
      case 'start': {
        const [take, passage] = args;
        current?.session.dispose();
        const session = passage
          ? engine.startMemorization(passage, {confirm: {after: 'next-word'}})
          : engine.startFreeRecitation();
        current = {take, session};
        session.subscribe(event => self.postMessage({take, event}));
        value = session.passage;
        break;
      }
      case 'audio':
        if (current?.take !== args[0]) throw new Error('Capture ended');
        await current.session.pushAudio(args[1], args[2]);
        break;
      case 'end': {
        if (current?.take !== args[0]) throw new Error('Capture ended');
        const {session} = current;
        await session.end();
        value = session.mistakes();
        break;
      }
      case 'cancel':
        if (current?.take === args[0]) {
          current.session.dispose();
          current = null;
        }
        break;
      default: throw new Error('Unknown action');
    }
    self.postMessage({id, value});
  } catch (error) {
    self.postMessage({id, error: error.message});
  }
};
