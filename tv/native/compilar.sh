#!/bin/sh
# Compilador: gcc-arm-linux-gnueabi. Teste no computador: python3 teste.py (qemu-user-static)
cd "$(dirname "$0")" && arm-linux-gnueabi-gcc -march=armv7-a -Os -static -s -Wall -Wno-parentheses -o libcontrole.so controle.c
