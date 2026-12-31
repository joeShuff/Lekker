import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useRef, useState } from "react";
import { scanCard } from "../api/cards";
import { ApiError } from "../api/client";
import type { ScannedCard } from "../api/types";
import { Button, ErrorText } from "./ui";

/** The longest side of a picture to look for a barcode in: enough for thin bars, and small enough to send several a second. */
const FRAME_SIZE = 1280;

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

/** What the camera sees now, or null while it's starting. */
async function frame(video: HTMLVideoElement): Promise<Blob | null> {
  if (!video.videoWidth) return null;
  const scale = Math.min(1, FRAME_SIZE / Math.max(video.videoWidth, video.videoHeight));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(video.videoWidth * scale);
  canvas.height = Math.round(video.videoHeight * scale);
  canvas.getContext("2d")?.drawImage(video, 0, 0, canvas.width, canvas.height);
  return new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.85));
}

/** Why the camera won't open, in words that say what to do about it. */
function cameraProblem(e: unknown) {
  const name = e instanceof Error ? e.name : "";
  if (name === "NotAllowedError") return t`Lekker isn't allowed to use the camera. Allow it in your browser's settings for this site, then try again.`;
  if (name === "NotFoundError") return t`This device doesn't have a camera.`;
  return t`Couldn't open the camera. Is another app using it?`;
}

/**
 * Looks for a barcode through the camera until it finds one. Nothing is saved, on the phone or the server.
 * It has to read the same thing twice in a row, so one blurred picture can't give a wrong number.
 */
export function CameraScan({ onFound, onCancel }: { onFound: (card: ScannedCard) => void; onCancel: () => void }) {
  const video = useRef<HTMLVideoElement>(null);
  const [error, setError] = useState<string | null>(null);
  const found = useRef(onFound);
  found.current = onFound;

  useEffect(() => {
    let stopped = false;
    let stream: MediaStream | undefined;

    const look = async () => {
      if (!navigator.mediaDevices?.getUserMedia) {
        setError(t`The camera only works when Lekker is opened over https.`);
        return;
      }
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment", width: { ideal: 1920 }, height: { ideal: 1080 } } });
        // Closed while the browser was still asking.
        if (stopped) return stream.getTracks().forEach((t) => t.stop());
        video.current!.srcObject = stream;
        await video.current!.play();
      } catch (e) {
        if (!stopped) setError(cameraProblem(e));
        return;
      }
      let last: ScannedCard | null = null;
      while (!stopped) {
        const picture = document.hidden ? null : await frame(video.current!);
        if (picture && !stopped) {
          try {
            const read = await scanCard(picture);
            if (stopped) return;
            if (last?.number === read.number && last.format === read.format) return found.current(read);
            last = read;
            setError(null);
          } catch (e) {
            if (stopped) return;
            last = null;
            // A 400 means there's no barcode in this one.
            const looking = e instanceof ApiError && e.status === 400;
            setError(looking ? null : t`Can't reach Lekker to read the barcode. Still trying…`);
            if (!looking) await wait(2000);
          }
        }
        await wait(150);
      }
    };
    look();
    return () => {
      stopped = true;
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, []);

  return (
    <div className="space-y-2">
      <video ref={video} muted playsInline aria-label={t`Camera`} className="aspect-[4/3] w-full rounded-2xl bg-black object-cover" />
      <p className="text-center text-sm text-stone-600"><Trans>Hold the barcode in front of the camera. It's read by itself, and no photo is saved.</Trans></p>
      <ErrorText error={error} />
      <Button type="button" variant="secondary" className="w-full" onClick={onCancel}><Trans>Cancel</Trans></Button>
    </div>
  );
}
