/** Takes a used invite out of the address, as it only works once and the app would offer to join with it again. */
export function forgetInvite() {
  const url = new URL(window.location.href);
  url.searchParams.delete("invite");
  window.history.replaceState(window.history.state, "", url);
}
