import { tokenStore } from './tokenStore';

beforeEach(() => localStorage.clear());

describe('tokenStore', () => {
  it('is unauthenticated until an access token is stored', () => {
    expect(tokenStore.isAuthenticated()).toBe(false);
    tokenStore.set('access-1', 'refresh-1');
    expect(tokenStore.isAuthenticated()).toBe(true);
    expect(tokenStore.getAccess()).toBe('access-1');
    expect(tokenStore.getRefresh()).toBe('refresh-1');
  });

  it('clears both tokens', () => {
    tokenStore.set('access-1', 'refresh-1');
    tokenStore.clear();
    expect(tokenStore.getAccess()).toBeNull();
    expect(tokenStore.getRefresh()).toBeNull();
    expect(tokenStore.isAuthenticated()).toBe(false);
  });

  it('keeps the old refresh token when a new one is not supplied', () => {
    tokenStore.set('access-1', 'refresh-1');
    tokenStore.set('access-2');
    expect(tokenStore.getAccess()).toBe('access-2');
    expect(tokenStore.getRefresh()).toBe('refresh-1');
  });
});
