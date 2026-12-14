*** Settings ***
Resource    layer0.resource
*** Test Cases ***
Nested Paths
    ${target}    Set Variable    Target Action
    Orchestrate    ${target}
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
