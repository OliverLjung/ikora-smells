*** Settings ***
Resource    first.resource
Resource    second.resource
*** Test Cases ***
Resource Search Order And Explicit Qualification
    Set Library Search Order    second    first
    first.Shared
    ${result}    Shared
    Should Be Equal    ${result}    second
