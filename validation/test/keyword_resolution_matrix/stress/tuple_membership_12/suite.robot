*** Settings ***
Resource    chain.resource
*** Test Cases ***
Chain tuple_membership_12
    ${target}=    Set Variable    Target Action
    Orchestrate    ${target}
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
