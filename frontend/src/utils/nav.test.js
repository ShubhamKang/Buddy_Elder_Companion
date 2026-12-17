import { bottomNavFor, homePathFor, menuFor } from './nav';

describe('homePathFor', () => {
  it('sends each role to its own home', () => {
    expect(homePathFor('ELDER')).toBe('/home');
    expect(homePathFor('BUDDY')).toBe('/buddy-dashboard');
    expect(homePathFor('ADMIN')).toBe('/admin');
  });
});

describe('role menus', () => {
  it('gives only elders the booking and SOS entries', () => {
    const elderPaths = menuFor('ELDER').map((m) => m.path);
    expect(elderPaths).toEqual(expect.arrayContaining(['/book', '/sos']));
    expect(menuFor('BUDDY').map((m) => m.path)).not.toContain('/sos');
  });

  it('gives buddies a dashboard tab in the bottom nav', () => {
    expect(bottomNavFor('BUDDY')[0].path).toBe('/buddy-dashboard');
    expect(bottomNavFor('ELDER')[0].path).toBe('/home');
  });
});
