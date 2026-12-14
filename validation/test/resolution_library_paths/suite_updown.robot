*** Settings ***
Library          ${CURDIR}/../libpath/lib/r15_probe_lib.py
*** Test Cases ***
F2 Library Path With Parent Segment
    R15 Probe Action    a
    R15 Probe Action    b
