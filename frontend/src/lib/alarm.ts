import { t } from "@lingui/core/macro";
import { formatSeconds } from "./durations";
import type { KitchenTimer } from "./timers";

let audio: AudioContext | null = null;

/** Browsers only allow sound after a tap, so this is called from one, ahead of the alarm. */
export function unlockAlarm() {
  try {
    audio ??= new AudioContext();
    if (audio.state !== "running") audio.resume().catch(() => {});
  } catch {
    // No Web Audio: the timer still shows and vibrates.
  }
}

function beep() {
  navigator.vibrate?.([300, 150, 300]);
  if (audio?.state !== "running") return;
  for (const [delay, pitch] of [[0, 880], [0.2, 1175], [0.4, 880]]) {
    const at = audio.currentTime + delay;
    const tone = audio.createOscillator();
    const volume = audio.createGain();
    tone.frequency.value = pitch;
    volume.gain.setValueAtTime(0.4, at);
    volume.gain.exponentialRampToValueAtTime(0.001, at + 0.18);
    tone.connect(volume).connect(audio.destination);
    tone.start(at);
    tone.stop(at + 0.2);
  }
}

/** Sounds and vibrates until the returned function is called. */
export function soundAlarm(): () => void {
  beep();
  const repeat = setInterval(beep, 1500);
  return () => {
    clearInterval(repeat);
    navigator.vibrate?.(0);
  };
}

export const canNotify = () => "Notification" in window;

/** Shows a notification for a finished timer when Lekker is running but not in front. */
export async function notifyFinished(timer: KitchenTimer) {
  if (!canNotify() || Notification.permission !== "granted" || document.visibilityState === "visible") return;
  const title = t`Time's up: ${timer.recipeName}`;
  const options = {
    body: t`Step ${timer.step}, ${formatSeconds(timer.seconds)}: ${timer.text}`,
    tag: timer.id,
    icon: "/icon-192.png",
    requireInteraction: true,
    data: { url: `${timer.page}#step-${timer.step}` },
  };
  // Phones only allow notifications through the service worker.
  const worker = await navigator.serviceWorker?.getRegistration().catch(() => undefined);
  if (worker) await worker.showNotification(title, options).catch(() => {});
}
