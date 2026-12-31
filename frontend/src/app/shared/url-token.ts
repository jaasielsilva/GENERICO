/**
 * Le o token de uso unico enviado por e-mail. Os links novos usam o fragmento (#token=...), que o navegador NAO
 * envia ao servidor, entao o token nao fica no log de acesso do nginx. Links antigos com ?token= continuam aceitos.
 */
export function tokenFromUrl(
  fragment: string | null | undefined,
  queryToken: string | undefined,
): string | undefined {
  if (fragment) {
    const fromFragment = new URLSearchParams(fragment).get('token');
    if (fromFragment) return fromFragment;
  }
  return queryToken || undefined;
}
