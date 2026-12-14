*** Settings ***
Library          ${CURDIR}/../lib/r15_probe_lib.py
*** Test Cases ***
F3 Library Path One Level Wrong Control
    R15 Probe Action    a
    R15 Probe Action    b
