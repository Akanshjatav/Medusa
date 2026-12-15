import { parseAppConfig } from './app-config';

describe('parseAppConfig', () => {
  it('accepts an empty or absolute API address and drops trailing slashes', () => {
    expect(parseAppConfig({ apiBaseUrl: '', instanceName: 'A' }).apiBaseUrl).toBe('');
    expect(parseAppConfig({ apiBaseUrl: 'https://a.example/', instanceName: 'A' }).apiBaseUrl).toBe(
      'https://a.example',
    );
  });

  it.each([
    null,
    {},
    { apiBaseUrl: 'javascript:alert(1)', instanceName: 'A' },
    { apiBaseUrl: '', instanceName: ' ' },
  ])('rejects %j', (value) => {
    expect(() => parseAppConfig(value)).toThrow('/config.json');
  });
});
