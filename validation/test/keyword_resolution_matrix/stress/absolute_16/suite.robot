*** Settings ***
Resource    chain.resource
*** Test Cases ***
Chain absolute_16
    ${target}=    Set Variable    Target Action
    Orchestrate    ${target}
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
