import { MediaQuery } from 'svelte/reactivity';

/** Phones, where the widgets stack one to a row (WellbeingDayEditor `.tiles`): values are set on flat bars instead of round dials. */
export const compactWidgets = new MediaQuery('max-width: 479px');
