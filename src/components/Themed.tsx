/**
 * Learn more about Light and Dark modes:
 * https://docs.expo.io/guides/color-schemes/
 */
import type React from 'react';
import { Text as DefaultText, View as DefaultView, StyleSheet } from 'react-native';

import { useColorScheme } from './useColorScheme';

import Colors from '@/constants/Colors';
import { fontForWeight } from '@/constants/fonts';
import { paletteFor } from '@/lib/themes';

type ThemeProps = {
  lightColor?: string;
  darkColor?: string;
};

export type TextProps = ThemeProps & React.ComponentProps<typeof DefaultText>;
export type ViewProps = ThemeProps & React.ComponentProps<typeof DefaultView>;

export function useThemeColor(
  props: { light?: string; dark?: string },
  colorName: keyof typeof Colors.light & keyof typeof Colors.dark,
) {
  const theme = useColorScheme();
  const colorFromProps = props[theme];

  if (colorFromProps) {
    return colorFromProps;
  } else {
    return Colors[theme][colorName];
  }
}

export function Text(props: TextProps) {
  const { style, lightColor, darkColor, ...otherProps } = props;
  const dark = useColorScheme() === 'dark';
  const override = dark ? darkColor : lightColor;
  const color = override ?? paletteFor(dark).text;
  // Inter everywhere (D115): choose the family for the weight, unless a font is set explicitly.
  const flat = StyleSheet.flatten(style) ?? {};
  const fontFamily = flat.fontFamily ?? fontForWeight(flat.fontWeight);

  return (
    <DefaultText
      style={[
        { color },
        style,
        {
          fontFamily,
          fontWeight: flat.fontFamily ? flat.fontWeight : 'normal',
          // The kit's body text has +2% tracking; a font set on purpose (the monospace log) keeps its own.
          letterSpacing:
            flat.letterSpacing ?? (flat.fontFamily ? undefined : (flat.fontSize ?? 14) * 0.02),
        },
      ]}
      {...otherProps}
    />
  );
}

export function View(props: ViewProps) {
  const { style, lightColor, darkColor, ...otherProps } = props;
  const dark = useColorScheme() === 'dark';
  const override = dark ? darkColor : lightColor;
  const backgroundColor = override ?? paletteFor(dark).canvas;

  return <DefaultView style={[{ backgroundColor }, style]} {...otherProps} />;
}
