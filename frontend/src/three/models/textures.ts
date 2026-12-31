import { CanvasTexture, RepeatWrapping, SRGBColorSpace } from 'three';

function texture(width: number, height: number, draw: (g: CanvasRenderingContext2D) => void): CanvasTexture {
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  draw(canvas.getContext('2d')!);
  const result = new CanvasTexture(canvas);
  result.colorSpace = SRGBColorSpace;
  result.anisotropy = 8;
  result.wrapS = RepeatWrapping;
  return result;
}

const font = (size: number) => `900 ${size}px Onest, system-ui, sans-serif`;

/** The art is drawn twice, so it repeats around the can. */
export const canLabel = () => texture(2048, 1024, (g) => {
  g.fillStyle = '#ff9a2e';
  g.fillRect(0, 0, 2048, 1024);
  for (const left of [0, 1024]) {
    const centre = left + 512;
    g.fillStyle = '#ffc37f';
    g.beginPath();
    g.arc(centre, 640, 250, 0, Math.PI * 2);
    g.fill();
    drawCitrus(g, centre, 640, 200, '#ffb04a', '#ff8a12');
    g.textAlign = 'center';
    g.fillStyle = '#ffffff';
    g.font = font(190);
    g.fillText('orange', centre, 270);
    g.fillStyle = '#1b1b1f';
    g.font = font(64);
    g.fillText('sparkling', centre, 360);
    g.fillText('blinkut  300 ml', centre, 960);
  }
});

export const bottleLabel = () => texture(2048, 768, (g) => {
  g.fillStyle = '#ffffff';
  g.fillRect(0, 0, 2048, 768);
  for (const left of [0, 1024]) {
    const centre = left + 512;
    g.textAlign = 'center';
    g.fillStyle = '#2f6b1f';
    g.font = font(230);
    g.fillText('lime', centre, 330);
    g.fillStyle = '#1b1b1f';
    g.font = font(68);
    g.fillText('cold pressed', centre, 450);
    g.fillText('blinkut  250 ml', centre, 670);
    drawCitrus(g, centre, 560, 46, '#d6ef8f', '#7fb52c');
  }
});

function drawCitrus(g: CanvasRenderingContext2D, x: number, y: number, r: number, flesh: string, rind: string) {
  g.fillStyle = rind;
  g.beginPath();
  g.arc(x, y, r, 0, Math.PI * 2);
  g.fill();
  g.fillStyle = '#fff6df';
  g.beginPath();
  g.arc(x, y, r * 0.88, 0, Math.PI * 2);
  g.fill();
  g.fillStyle = flesh;
  for (let i = 0; i < 10; i++) {
    const angle = (i / 10) * Math.PI * 2;
    g.beginPath();
    g.moveTo(x + Math.cos(angle + 0.31) * r * 0.1, y + Math.sin(angle + 0.31) * r * 0.1);
    g.arc(x, y, r * 0.8, angle + 0.05, angle + 0.58);
    g.closePath();
    g.fill();
  }
}

export const citrusFace = (flesh: string, rind: string) =>
  texture(512, 512, (g) => drawCitrus(g, 256, 256, 256, flesh, rind));
