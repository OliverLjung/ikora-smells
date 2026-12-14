*** Settings ***
Library    firstlib.py    AS    Alpha
Library    secondlib.py    AS    Beta
Test Setup    Set Library Search Order    Beta    Alpha
*** Test Cases ***
Search Order From Setup
    ${result}    Shared
    Should Be Equal    ${result}    beta
