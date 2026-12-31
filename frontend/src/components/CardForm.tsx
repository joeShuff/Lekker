import { i18n } from "@lingui/core";
import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useRef, useState, type FormEvent } from "react";
import { Check, Image, Pipette, ScanBarcode } from "lucide-react";
import { useDeleteCard, useSaveCard, useScanCard } from "../api/cards";
import { useShops } from "../api/shopping";
import type { LoyaltyCard, LoyaltyCardInput } from "../api/types";
import { cardColours, cardFormats, cardStyle } from "../lib/cards";
import { CameraScan } from "./CameraScan";
import { ColourWheel } from "./ColourWheel";
import { Button, ErrorText, Field, Input, Select, Textarea, cx } from "./ui";

/** Adds a card, or changes this one. */
export function CardForm({ card, onDone, onDeleted }: { card?: LoyaltyCard; onDone: (saved: LoyaltyCard) => void; onDeleted?: () => void }) {
  const [form, setForm] = useState<LoyaltyCardInput>(() => ({
    name: card?.name ?? "",
    number: card?.number ?? "",
    format: card ? (card.format ?? null) : "CODE_128",
    colour: card?.colour ?? Object.keys(cardColours)[0],
    shopId: card?.shopId ?? null,
    note: card?.note ?? "",
  }));
  const update = (patch: Partial<LoyaltyCardInput>) => setForm((f) => ({ ...f, ...patch }));
  const shops = useShops();
  const photo = useRef<HTMLInputElement>(null);
  const scan = useScanCard();
  const [camera, setCamera] = useState(false);
  const [wheel, setWheel] = useState(false);
  const save = useSaveCard(card?.id);
  const remove = useDeleteCard();

  const chooseShop = (id: number | null) => {
    const shop = shops.data?.find((s) => s.id === id);
    setForm((f) => ({ ...f, shopId: id, name: f.name.trim() || !shop ? f.name : shop.name }));
  };
  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.mutate(form, { onSuccess: onDone });
  };

  const ownColour = !(form.colour in cardColours);

  return (
    <form className="space-y-4" onSubmit={submit}>
      {camera ? (
        <CameraScan
          onFound={(found) => {
            update(found);
            setCamera(false);
          }}
          onCancel={() => setCamera(false)}
        />
      ) : (
        <div className="space-y-1">
          <div className="flex gap-2">
            <Button
              type="button"
              variant="secondary"
              className="flex-1"
              disabled={scan.isPending}
              onClick={() => {
                scan.reset();
                setCamera(true);
              }}
            >
              <ScanBarcode className="size-4" /> <Trans>Use the camera</Trans>
            </Button>
            <Button type="button" variant="secondary" className="flex-1" busy={scan.isPending} onClick={() => photo.current?.click()}>
              {!scan.isPending && <Image className="size-4" />} {scan.isPending ? t`Reading…` : t`Pick a photo`}
            </Button>
          </div>
          <p className="text-xs text-stone-500"><Trans>Scan the barcode with your camera, or pick a screenshot of the shop's app.</Trans></p>
          <input
            ref={photo}
            type="file"
            accept="image/*"
            aria-label={t`Photo of the card`}
            hidden
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) scan.mutate(file, { onSuccess: update });
              e.target.value = "";
            }}
          />
          <ErrorText error={scan.error} />
        </div>
      )}
      <Field label={t`Shop`} hint={t`Shows the card on your shopping list while you're shopping there.`}>
        <Select value={form.shopId ?? ""} onChange={(e) => chooseShop(e.target.value ? Number(e.target.value) : null)}>
          <option value=""><Trans>None</Trans></option>
          {shops.data?.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
        </Select>
      </Field>
      <Field label={t`Name`}>
        <Input value={form.name} onChange={(e) => update({ name: e.target.value })} placeholder={t`e.g. Clubcard`} />
      </Field>
      <Field label={t`Number`}>
        <Input value={form.number} onChange={(e) => update({ number: e.target.value })} autoComplete="off" autoCapitalize="off" spellCheck={false} />
      </Field>
      <Field label={t`Kind`} hint={t`A scan fills this in. If you type the number, pick the kind that looks like the one on the card.`}>
        <Select value={form.format ?? ""} onChange={(e) => update({ format: e.target.value || null })}>
          {Object.entries(cardFormats).map(([code, label]) => <option key={code} value={code}>{i18n._(label)}</option>)}
          <option value=""><Trans>Only a number</Trans></option>
        </Select>
      </Field>
      <div className="space-y-1">
        <span className="block text-sm font-medium text-stone-700"><Trans>Colour</Trans></span>
        <div className="flex flex-wrap gap-2">
          <div className="contents" role="radiogroup" aria-label={t`Colour`}>
            {Object.entries(cardColours).map(([colour, label]) => (
              <button
                key={colour}
                type="button"
                role="radio"
                aria-checked={form.colour === colour}
                aria-label={i18n._(label)}
                onClick={() => {
                  update({ colour });
                  setWheel(false);
                }}
                className="flex size-9 items-center justify-center rounded-full text-white"
                style={{ backgroundColor: colour }}
              >
                {form.colour === colour && <Check className="size-5" />}
              </button>
            ))}
          </div>
          <button
            type="button"
            aria-label={t`Pick another colour`}
            aria-expanded={wheel}
            onClick={() => setWheel(!wheel)}
            className={cx(
              "flex size-9 items-center justify-center rounded-full ring-1 ring-stone-500/30 ring-inset",
              !ownColour && "bg-[conic-gradient(red,yellow,lime,aqua,blue,magenta,red)]",
            )}
            style={ownColour ? cardStyle(form.colour) : undefined}
          >
            {ownColour ? <Check className="size-5" /> : <span className="rounded-full bg-white p-1 text-black"><Pipette className="size-4" /></span>}
          </button>
        </div>
        {wheel && <ColourWheel colour={form.colour} bright={!ownColour} onChange={(colour) => update({ colour })} />}
      </div>
      <Field label={t`Note`}>
        <Textarea rows={2} value={form.note ?? ""} onChange={(e) => update({ note: e.target.value })} />
      </Field>
      <ErrorText error={save.error ?? remove.error} />
      <Button type="submit" className="w-full" busy={save.isPending} disabled={!form.name.trim() || !form.number.trim()}><Trans>Save</Trans></Button>
      {card && (
        <Button
          type="button"
          variant="danger"
          className="w-full"
          busy={remove.isPending}
          onClick={() => confirm(t`Delete the ${card.name} card for everyone in the household?`) && remove.mutate(card.id, { onSuccess: onDeleted })}
        >
          <Trans>Delete</Trans>
        </Button>
      )}
    </form>
  );
}
