import { AudioLines, Cpu, FileText, SlidersHorizontal, Volume2 } from 'lucide-react';
import { useEffect, useState } from 'react';
import { calculateStageActivation, type PipelineStageId } from '../audioPipeline';
export const CYCLE_MS = 2400;
const NODE_RADIUS = 11.5;
const ICON_CENTER_X = 28;

export const STAGE_ICONS: Record<PipelineStageId, typeof FileText> = {
  track: FileText,
  decoder: Cpu,
  resampler: SlidersHorizontal,
  dsp: AudioLines,
  output: Volume2,
};

function cleanDeviceLabel(raw: string): string {
  return raw.replace(/^Default\s*-\s*/i, '').trim() || 'System Default';
}

export function useOutputDeviceLabel(open: boolean, sinkId: string | null): string | null {
  const [label, setLabel] = useState<string | null>(null);

  useEffect(() => {
    if (!open || typeof navigator === 'undefined' || !navigator.mediaDevices?.enumerateDevices) return;
    let cancelled = false;

    const refresh = async () => {
      try {
        const devices = await navigator.mediaDevices.enumerateDevices();
        if (cancelled) return;
        const outputs = devices.filter((d) => d.kind === 'audiooutput');
        const targetId = sinkId || 'default';
        const matched =
          outputs.find((d) => d.deviceId === targetId) ??
          outputs.find((d) => d.deviceId === 'default') ??
          outputs[0];
        const rawLabel = matched?.label?.trim();
        setLabel(rawLabel ? cleanDeviceLabel(rawLabel) : null);
      } catch {
        if (!cancelled) setLabel(null);
      }
    };

    void refresh();
    navigator.mediaDevices.addEventListener?.('devicechange', refresh);
    return () => {
      cancelled = true;
      navigator.mediaDevices.removeEventListener?.('devicechange', refresh);
    };
  }, [open, sinkId]);

  return label;
}

export function drawSignalCanvas(
  canvas: HTMLCanvasElement,
  width: number,
  height: number,
  centersY: number[],
  phase: number,
  pulseAlpha: number,
) {
  const dpr = window.devicePixelRatio || 1;
  const targetW = Math.max(1, Math.round(width * dpr));
  const targetH = Math.max(1, Math.round(height * dpr));
  if (canvas.width !== targetW || canvas.height !== targetH) {
    canvas.width = targetW;
    canvas.height = targetH;
  }

  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, width, height);

  if (centersY.length === 0) return;
  const firstY = centersY[0]!;
  const lastY = centersY[centersY.length - 1]!;

  const segments: Array<{ start: number; end: number }> = [];
  for (let i = 0; i < centersY.length - 1; i++) {
    const start = centersY[i]! + NODE_RADIUS + 1.2;
    const end = centersY[i + 1]! - NODE_RADIUS - 1.2;
    if (end <= start) continue;
    segments.push({ start, end });

    ctx.lineCap = 'round';
    ctx.strokeStyle = 'rgba(255, 255, 255, 0.08)';
    ctx.lineWidth = 4.5;
    ctx.beginPath();
    ctx.moveTo(ICON_CENTER_X, start);
    ctx.lineTo(ICON_CENTER_X, end);
    ctx.stroke();

    ctx.strokeStyle = 'rgba(255, 255, 255, 0.28)';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(ICON_CENTER_X, start);
    ctx.lineTo(ICON_CENTER_X, end);
    ctx.stroke();
  }

  if (pulseAlpha > 0.005 && lastY > firstY) {
    const travel = lastY - firstY;
    const s = Math.max(0, Math.min(1, phase / 0.85));
    const headY = phase <= 0.85 ? firstY + travel * s : lastY;
    const fade = phase <= 0.85 ? 1 : phase <= 0.95 ? Math.max(0, 1 - (phase - 0.85) / 0.1) : 0;

    const strength = pulseAlpha * fade;
    if (strength > 0.005) {
      const tailLen = 38;
      const leadLen = 8;
      const gradStart = headY - tailLen;
      const gradEnd = headY + leadLen;

      const coreBrush = ctx.createLinearGradient(ICON_CENTER_X, gradStart, ICON_CENTER_X, gradEnd);
      coreBrush.addColorStop(0, 'rgba(255, 255, 255, 0)');
      coreBrush.addColorStop(0.5, `rgba(255, 255, 255, ${(0.45 * strength).toFixed(3)})`);
      coreBrush.addColorStop(0.86, `rgba(255, 255, 255, ${(0.98 * strength).toFixed(3)})`);
      coreBrush.addColorStop(1, 'rgba(255, 255, 255, 0)');

      const haloBrush = ctx.createLinearGradient(ICON_CENTER_X, gradStart, ICON_CENTER_X, gradEnd);
      haloBrush.addColorStop(0, 'rgba(255, 255, 255, 0)');
      haloBrush.addColorStop(0.6, `rgba(255, 255, 255, ${(0.16 * strength).toFixed(3)})`);
      haloBrush.addColorStop(0.88, `rgba(255, 255, 255, ${(0.32 * strength).toFixed(3)})`);
      haloBrush.addColorStop(1, 'rgba(255, 255, 255, 0)');

      ctx.save();
      ctx.lineCap = 'butt';
      for (const seg of segments) {
        const pStart = Math.max(seg.start, gradStart);
        const pEnd = Math.min(seg.end, gradEnd);
        if (pEnd <= pStart) continue;

        ctx.strokeStyle = haloBrush;
        ctx.lineWidth = 6;
        ctx.beginPath();
        ctx.moveTo(ICON_CENTER_X, pStart);
        ctx.lineTo(ICON_CENTER_X, pEnd);
        ctx.stroke();

        ctx.strokeStyle = coreBrush;
        ctx.lineWidth = 2.25;
        ctx.beginPath();
        ctx.moveTo(ICON_CENTER_X, pStart);
        ctx.lineTo(ICON_CENTER_X, pEnd);
        ctx.stroke();

        if (headY >= seg.start && headY <= seg.end) {
          const pipGlow = ctx.createRadialGradient(ICON_CENTER_X, headY, 0, ICON_CENTER_X, headY, 7);
          pipGlow.addColorStop(0, `rgba(255, 255, 255, ${(0.38 * strength).toFixed(3)})`);
          pipGlow.addColorStop(1, 'rgba(255, 255, 255, 0)');
          ctx.fillStyle = pipGlow;
          ctx.beginPath();
          ctx.arc(ICON_CENTER_X, headY, 7, 0, Math.PI * 2);
          ctx.fill();

          ctx.fillStyle = `rgba(255, 255, 255, ${(0.98 * strength).toFixed(3)})`;
          ctx.beginPath();
          ctx.arc(ICON_CENTER_X, headY, 1.75, 0, Math.PI * 2);
          ctx.fill();
        }
      }
      ctx.restore();
    }
  }

  for (const centerY of centersY) {
    const act = calculateStageActivation(centerY, firstY, lastY, phase, pulseAlpha);
    const haloRadius = NODE_RADIUS + 10 + 4 * act;
    const halo = ctx.createRadialGradient(ICON_CENTER_X, centerY, 0, ICON_CENTER_X, centerY, haloRadius);
    halo.addColorStop(0, `rgba(255, 255, 255, ${(0.1 + 0.24 * act).toFixed(3)})`);
    halo.addColorStop(0.55, `rgba(255, 255, 255, ${(0.03 + 0.1 * act).toFixed(3)})`);
    halo.addColorStop(1, 'rgba(255, 255, 255, 0)');
    ctx.fillStyle = halo;
    ctx.beginPath();
    ctx.arc(ICON_CENTER_X, centerY, haloRadius, 0, Math.PI * 2);
    ctx.fill();

    if (act > 0.01) {
      ctx.strokeStyle = `rgba(255, 255, 255, ${(0.78 * act).toFixed(3)})`;
      ctx.lineWidth = 1.25;
      ctx.beginPath();
      ctx.arc(ICON_CENTER_X, centerY, NODE_RADIUS + 1.2, 0, Math.PI * 2);
      ctx.stroke();
    }

    ctx.fillStyle = '#131315';
    ctx.beginPath();
    ctx.arc(ICON_CENTER_X, centerY, NODE_RADIUS, 0, Math.PI * 2);
    ctx.fill();

    ctx.strokeStyle = `rgba(255, 255, 255, ${(0.35 + 0.55 * act).toFixed(3)})`;
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.arc(ICON_CENTER_X, centerY, NODE_RADIUS, 0, Math.PI * 2);
    ctx.stroke();
  }
}
