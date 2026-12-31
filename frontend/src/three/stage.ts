import {
  DirectionalLight, Material, Mesh, NeutralToneMapping, Object3D, PMREMGenerator, Scene, Texture, WebGLRenderer,
} from 'three';
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js';

/** The renderer and lights shared by the live hero and the still pictures, so they match. */
export function createStage(canvas: HTMLCanvasElement) {
  const renderer = new WebGLRenderer({ canvas, antialias: true, alpha: true });
  renderer.toneMapping = NeutralToneMapping;
  renderer.toneMappingExposure = 1.05;

  const scene = new Scene();
  const generator = new PMREMGenerator(renderer);
  const room = new RoomEnvironment();
  const environment = generator.fromScene(room, 0.04);
  scene.environment = environment.texture;
  scene.environmentIntensity = 0.75;
  dispose(room);
  generator.dispose();

  const key = new DirectionalLight('#ffffff', 2.4);
  key.position.set(-4, 6, 6);
  const rim = new DirectionalLight('#ffffff', 1.4);
  rim.position.set(6, 1, -3);
  scene.add(key, rim);

  return {
    renderer,
    scene,
    destroy() {
      dispose(scene);
      environment.dispose();
      renderer.dispose();
    },
  };
}

/** Frees the geometries, materials and textures of an object and everything in it. */
export function dispose(root: Object3D) {
  root.traverse((node) => {
    const mesh = node as Mesh;
    mesh.geometry?.dispose();
    for (const material of ([] as Material[]).concat(mesh.material ?? [])) {
      Object.values(material).filter((value) => value instanceof Texture).forEach((map) => map.dispose());
      material.dispose();
    }
  });
}
