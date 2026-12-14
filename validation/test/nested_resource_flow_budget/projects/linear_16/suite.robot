*** Settings ***
Resource    layer0.resource
*** Test Cases ***
Linear While Chain
    ${target}    Set Variable    Target Action
    Node 0    ${target}
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
