import { Group, Mesh, MeshBasicMaterial, PerspectiveCamera, PlaneGeometry, SRGBColorSpace, TextureLoader } from 'three';
import type { Model, Product } from '../api/types';
import { berry } from './models/berry';
import { bottle } from './models/bottle';
import { can } from './models/can';
import { donut } from './models/donut';
import { leaf } from './models/leaf';
import { limeSlice, orangeSlice } from './models/slice';
import { createStage } from './stage';

export interface Hero {
  /** 0 to 2: which product is on stage. */
  progress: number;
  intro(): void;
  look(x: number, y: number): void;
  spin(): void;
  onSlow: () => void;
  dispose(): void;
}

const MODELS: Record<Model, () => Group> = { can, donut, bottle };
const PIECES: Record<Model, (() => Group)[]> = {
  can: [orangeSlice, orangeSlice, leaf, orangeSlice, orangeSlice],
  donut: [berry, berry, leaf, berry, berry],
  bottle: [limeSlice, leaf, limeSlice, limeSlice, leaf],
};
/** x, y, depth and size of the five floating pieces. */
const SPOTS = [[-2.35, 1.15, -0.8, 1], [2.3, 1.35, 0.4, 0.85], [-2.05, -1.25, 0.9, 0.75], [2.55, -0.85, -1.5, 1.05],
  [1.35, 2.05, -2.4, 0.9]];

const INTRO_SECONDS = 1.4;
const SPIN_SECONDS = 0.9;
const SAMPLE_FRAMES = 30;
const PIXEL_STEPS = [1, 0.6];
const NARROW = 0.9;

const easeOutBack = (t: number) => 1 + 2.2 * (t - 1) ** 3 + 1.2 * (t - 1) ** 2;
const easeOut = (t: number) => 1 - (1 - t) ** 3;
const clamp = (value: number) => Math.min(1, Math.max(0, value));

function picture(url: string, onLoad: () => void): Group {
  const texture = new TextureLoader().load(url, onLoad);
  texture.colorSpace = SRGBColorSpace;
  const group = new Group();
  group.add(new Mesh(new PlaneGeometry(3.8, 3.8), new MeshBasicMaterial({ map: texture, transparent: true })));
  return group;
}

export function createHero(canvas: HTMLCanvasElement, { calm, products }: { calm: boolean; products: Product[] }): Hero {
  const stage = createStage(canvas);
  const { renderer, scene } = stage;
  const camera = new PerspectiveCamera(28, 1, 0.1, 50);
  camera.position.z = 11.4;

  let dirty = true;
  const items = products.map((product) => {
    const root = new Group();
    const body = product.model ? MODELS[product.model]() : picture(product.imageUrl, () => (dirty = true));
    const pieces = (product.model ? PIECES[product.model] : []).map((make, i) => {
      const piece = make();
      piece.rotation.set(i * 0.7, i * 1.3, i * 0.9);
      return piece;
    });
    root.add(body, ...pieces);
    scene.add(root);
    return { root, body, pieces };
  });

  let progress = 0;
  const pointer = { x: 0, y: 0 };
  const eased = { x: 0, y: 0 };
  let introStart = -1;
  let spinStart = -1;
  let frame = 0;
  let last = 0;
  let onScreen = true;
  let pixelRatio = Math.min(window.devicePixelRatio, 2);
  let samples = 0;
  let elapsed = 0;
  let failed = false;

  const resize = () => {
    const { clientWidth: width, clientHeight: height } = canvas;
    if (!width || !height) {
      return;
    }
    renderer.setPixelRatio(pixelRatio);
    renderer.setSize(width, height, false);
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
    dirty = true;
  };

  const draw = (now: number, delta: number) => {
    const follow = 1 - Math.exp(-delta * 7);
    eased.x += (pointer.x - eased.x) * follow;
    eased.y += (pointer.y - eased.y) * follow;
    const narrow = camera.aspect < NARROW;
    const spread = Math.min(1, Math.max(0.45, camera.aspect / 1.35));
    const intro = calm || introStart < 0 ? 1 : clamp((now - introStart) / (INTRO_SECONDS * 1000));
    const spin = spinStart < 0 ? 1 : clamp((now - spinStart) / (SPIN_SECONDS * 1000));
    const time = calm ? 0 : now / 1000;

    items.forEach(({ root, body, pieces }, i) => {
      const d = progress - i;
      const a = clamp((Math.abs(d) - 0.14) / 0.86);
      const e = a * a * (3 - 2 * a);
      root.visible = Math.abs(d) < 1;
      if (!root.visible) {
        return;
      }
      const entering = i === 0 ? intro : 1;
      root.position.y = 6.4 * e * Math.sign(d) - 6 * (1 - easeOutBack(entering)) + (narrow ? 0.6 : 0);
      root.scale.setScalar((narrow ? 0.72 : 1) * (1 - 0.35 * e));

      body.rotation.y = eased.x * 0.85 + d * 1.6 * Math.PI
        + (1 - easeOut(entering)) * Math.PI * 2 + (spin < 1 ? easeOut(spin) * Math.PI * 2 : 0);
      body.rotation.x = eased.y * 0.45;
      body.rotation.z = calm ? -0.08 : -0.08 + Math.sin(time * 0.8) * 0.02;
      body.position.set(eased.x * 0.3, -eased.y * 0.3 + Math.sin(time * 1.3) * 0.06, 0);

      pieces.forEach((piece, j) => {
        const [x, y, z, size] = SPOTS[j];
        const pull = 1 - 0.6 * e;
        const depth = (z + 3) * 0.09;
        piece.position.set(
          x * spread * pull + eased.x * depth,
          y * pull - eased.y * depth + Math.sin(time * 1.1 + j * 1.7) * 0.09,
          z);
        piece.scale.setScalar(size * (narrow ? 0.8 : 1));
        piece.rotation.y = j * 1.3 + Math.sin(time * 0.5 + j) * 0.4 + d * 2;
      });
    });
    renderer.render(scene, camera);
  };

  /** Lowers the resolution, then gives up, when frames take too long. */
  const measure = (milliseconds: number) => {
    elapsed += milliseconds;
    if (++samples < SAMPLE_FRAMES && elapsed < 1000) {
      return;
    }
    const average = elapsed / samples;
    samples = 0;
    elapsed = 0;
    const next = PIXEL_STEPS.find((step) => step < pixelRatio);
    if (average > 200 || (average > 90 && next === undefined)) {
      failed = true;
      api.onSlow();
    } else if (average > 45 && next !== undefined) {
      pixelRatio = next;
      resize();
    }
  };

  const loop = (now: number) => {
    frame = 0;
    const milliseconds = last ? now - last : 16;
    if (last && !calm) {
      measure(milliseconds);
    }
    last = now;
    // with reduced motion nothing moves by itself, so draw only after a change
    if (!failed && (!calm || dirty)) {
      dirty = false;
      draw(now, Math.min(milliseconds, 100) / 1000);
    }
    schedule();
  };
  const schedule = () => {
    if (!frame && !failed && onScreen && !document.hidden) {
      frame = requestAnimationFrame(loop);
    } else if (!onScreen || document.hidden) {
      last = 0; // a pause is not a slow frame
    }
  };

  const visibility = new IntersectionObserver(([entry]) => {
    onScreen = entry.isIntersecting;
    schedule();
  });
  visibility.observe(canvas);
  const sizes = new ResizeObserver(resize);
  sizes.observe(canvas);
  document.addEventListener('visibilitychange', schedule);
  resize();
  schedule();

  const api: Hero = {
    get progress() {
      return progress;
    },
    set progress(value) {
      progress = value;
      dirty = true;
    },
    intro: () => {
      introStart = performance.now();
    },
    look: (x, y) => {
      pointer.x = x;
      pointer.y = y;
    },
    spin: () => {
      if (!calm) {
        spinStart = performance.now();
      }
    },
    onSlow: () => undefined,
    dispose: () => {
      failed = true;
      cancelAnimationFrame(frame);
      visibility.disconnect();
      sizes.disconnect();
      document.removeEventListener('visibilitychange', schedule);
      stage.destroy();
    },
  };
  return api;
}
