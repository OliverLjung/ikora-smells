*** Settings ***
Library          ${CURDIR}/lib/r15_probe_lib.py
*** Test Cases ***
F1 Library In A Subfolder Through Curdir
    R15 Probe Action    a
    R15 Probe Action    b
