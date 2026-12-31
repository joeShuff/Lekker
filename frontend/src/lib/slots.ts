import { i18n } from "@lingui/core";
import { msg } from "@lingui/core/macro";
import type { Slot } from "../api/types";

const labels = { breakfast: msg`Breakfast`, lunch: msg`Lunch`, dinner: msg`Dinner`, snack: msg`Snack` };

export const slots = Object.keys(labels) as Slot[];
export const slotLabel = (slot: Slot) => i18n._(labels[slot]);
