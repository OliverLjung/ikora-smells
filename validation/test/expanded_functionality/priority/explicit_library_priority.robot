*** Settings ***
Library    firstlib.py    AS    Alpha
Library    secondlib.py    AS    Beta
*** Test Cases ***
Set Library Search Order For Duplicates
    Set Library Search Order    Beta    Alpha
    ${result}    Shared
    Should Be Equal    ${result}    beta
