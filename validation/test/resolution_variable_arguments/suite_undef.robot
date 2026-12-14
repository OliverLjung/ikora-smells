*** Settings ***
Variables         names_vars.py
*** Test Cases ***
W3 Name From Undefined Variable Control
    Run Keyword    ${NAME_ZZ}
