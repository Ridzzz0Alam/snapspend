import { useColorScheme as useColorSchemeCore } from 'react-native';

import { useColorMode } from '@/hooks/useAppTheme';

export const useColorScheme = (): 'light' | 'dark' => {
  const coreScheme = useColorSchemeCore();
  const mode = useColorMode();
  if (mode === 'light' || mode === 'dark') return mode;
  return coreScheme === 'dark' ? 'dark' : 'light';
};
