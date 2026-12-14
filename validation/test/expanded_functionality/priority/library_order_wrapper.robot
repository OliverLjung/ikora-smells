*** Settings ***
Library    firstlib.py    AS    Alpha
Library    secondlib.py    AS    Beta
*** Test Cases ***
Search Order With Dynamic Call
    Set Library Search Order    Beta    Alpha
    ${result}    Run Keyword    Shared
    Should Be Equal    ${result}    beta
