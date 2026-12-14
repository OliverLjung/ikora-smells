*** Settings ***
Resource    first.resource
Resource    second.resource
*** Test Cases ***
Resource Search Order For Duplicates
    Set Library Search Order    second    first
    ${result}    Shared
    Should Be Equal    ${result}    second
