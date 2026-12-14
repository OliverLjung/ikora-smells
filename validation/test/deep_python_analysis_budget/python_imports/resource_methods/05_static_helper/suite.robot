*** Settings ***
Library    bootstrap.py
Resource    resources/nested/relay.resource
*** Test Cases ***
Unqualified
    Load Resource    ${CURDIR}/resources/nested/${RESOURCE_FILE}
    ${value}    Resource Action
    Should Be Equal    ${value}    loaded
Qualified
    Load Resource    ${CURDIR}/resources/nested/${RESOURCE_FILE}
    ${value}    task.Resource Action
    Should Be Equal    ${value}    loaded
