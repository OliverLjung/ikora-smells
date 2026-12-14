*** Settings ***
Resource    layer0.resource
*** Test Cases ***
Nested Paths
    ${target}    Set Variable    Target Action
    Orchestrate    ${target}
    ${result}    Runtime Tool.Launch Action
    Should Be Equal    ${result}    reached
*** Keywords ***
Target Action
    No Operation
