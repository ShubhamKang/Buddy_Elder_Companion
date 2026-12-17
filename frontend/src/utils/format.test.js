import { errorMessage, formatMoney, initials, timeAgo } from './format';

describe('formatMoney', () => {
  it('formats rupees with Indian digit grouping', () => {
    expect(formatMoney(150000)).toMatch(/₹\s?1,50,000/);
  });

  it('treats missing values as zero', () => {
    expect(formatMoney(undefined)).toMatch(/₹\s?0/);
  });
});

describe('timeAgo', () => {
  const ago = (ms) => new Date(Date.now() - ms).toISOString();

  it('says just now for recent timestamps', () => {
    expect(timeAgo(ago(5 * 1000))).toBe('just now');
  });

  it('reports minutes, hours and days', () => {
    expect(timeAgo(ago(5 * 60 * 1000))).toBe('5 min ago');
    expect(timeAgo(ago(3 * 60 * 60 * 1000))).toBe('3 h ago');
    expect(timeAgo(ago(2 * 24 * 60 * 60 * 1000))).toBe('2 d ago');
  });

  it('returns an empty string for no value', () => {
    expect(timeAgo(null)).toBe('');
  });
});

describe('errorMessage', () => {
  it('joins validation violations from the API', () => {
    const err = { response: { data: { violations: [{ message: 'Email is invalid' }, { message: 'Password too short' }] } } };
    expect(errorMessage(err)).toBe('Email is invalid. Password too short');
  });

  it('uses the API message when present', () => {
    expect(errorMessage({ response: { data: { message: 'Booking not found' } } })).toBe('Booking not found');
  });

  it('explains network failures', () => {
    expect(errorMessage({ code: 'ERR_NETWORK' })).toMatch(/Cannot reach the server/);
  });

  it('falls back to the supplied text', () => {
    expect(errorMessage({}, 'Custom fallback')).toBe('Custom fallback');
  });
});

describe('initials', () => {
  it('takes the first letter of up to two words', () => {
    expect(initials('Asha Rao Kumar')).toBe('AR');
  });

  it('returns a placeholder for an empty name', () => {
    expect(initials('')).toBe('?');
  });
});
