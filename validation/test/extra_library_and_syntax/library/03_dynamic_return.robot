*** Settings ***
Library    dynamic_lib.py
*** Test Cases ***
03_dynamic_return
    ${name}    Dynamic Return
    Run Keyword    ${name}
