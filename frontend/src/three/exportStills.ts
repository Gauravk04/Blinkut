import { Box3, Group, PerspectiveCamera, Sphere, Vector3 } from 'three';
import '../styles/tokens.css';
import { berry } from './models/berry';
import { bottle } from './models/bottle';
import { can } from './models/can';
import { donut } from './models/donut';
import { leaf } from './models/leaf';
import { avocado, oranges, strawberries } from './models/produce';
import { limeSlice, orangeSlice } from './models/slice';
import { createStage, dispose } from './stage';

const SIZE = 640;
/** name, model and the turn that shows it best */
const STILLS: [string, () => Group, [number, number, number]][] = [
  ['can', can, [0.1, -0.15, -0.14]],
  ['bottle', bottle, [0.1, -0.15, 0.14]],
  ['donut', donut, [0, 0, -0.15]],
  ['strawberries', strawberries, [0.15, 0, 0]],
  ['avocado', avocado, [0, -0.35, -0.3]],
  ['oranges', oranges, [0.2, 0, 0]],
  ['strawberry', berry, [0.3, 0, -0.3]],
  ['orange-slice', orangeSlice, [0.2, 0.4, 0]],
  ['lime-slice', limeSlice, [0.2, -0.4, 0]],
  ['leaf', leaf, [0.2, 0.3, -0.5]],
];

await Promise.all([document.fonts.load('900 100px Onest'), document.fonts.ready]);
const canvas = document.createElement('canvas');
const { renderer, scene } = createStage(canvas);
renderer.setSize(SIZE, SIZE, false);
const camera = new PerspectiveCamera(24, 1, 0.1, 100);

for (const [name, make, rotation] of STILLS) {
  const model = make();
  model.rotation.set(...rotation);
  scene.add(model);
  const sphere = new Box3().setFromObject(model, true).getBoundingSphere(new Sphere());
  const box = new Box3().setFromObject(model, true).getSize(new Vector3());
  // fit the taller of width and height, seen slightly from above
  const half = Math.max(box.x, box.y, box.z * 0.6) / 2;
  const distance = (half / Math.tan((camera.fov * Math.PI) / 360)) * 1.12 + box.z / 2;
  camera.position.set(sphere.center.x, sphere.center.y + distance * 0.18, sphere.center.z + distance);
  camera.lookAt(sphere.center);
  renderer.render(scene, camera);

  const url = canvas.toDataURL('image/webp', 0.9);
  const link = document.createElement('a');
  link.href = url;
  link.download = `${name}.webp`;
  link.innerHTML = `<img src="${url}" width="200" height="200" alt="${name}">`;
  document.body.append(link);
  scene.remove(model);
  dispose(model);
}
document.body.dataset.done = 'true';
