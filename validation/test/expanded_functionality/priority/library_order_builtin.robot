*** Settings ***
Library    firstlib.py    AS    Alpha
Library    secondlib.py    AS    Beta
*** Test Cases ***
Builtin Qualified Search Order
    BuiltIn.Set Library Search Order    Alpha    Beta
    ${result}    Shared
    Should Be Equal    ${result}    alpha
