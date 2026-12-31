import { describe, expect, it } from 'vitest';
import { tokenFromUrl } from './url-token';

describe('tokenFromUrl', () => {
  it('prefere o token do fragmento (#token=)', () => {
    expect(tokenFromUrl('token=abc-123', 'antigo')).toBe('abc-123');
  });

  it('aceita o formato antigo (?token=) quando nao ha fragmento', () => {
    expect(tokenFromUrl(null, 'antigo')).toBe('antigo');
  });

  it('devolve undefined sem token', () => {
    expect(tokenFromUrl('outra=coisa', undefined)).toBeUndefined();
    expect(tokenFromUrl(undefined, '')).toBeUndefined();
  });
});
