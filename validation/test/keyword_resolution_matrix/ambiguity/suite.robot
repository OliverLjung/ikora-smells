*** Settings ***
Library    alpha.py    AS    Alpha
Library    beta.py    AS    Beta
Library    selector.py
Resource    first.resource
Resource    second.resource

*** Test Cases ***
Runtime Library Order From Library Return
    ${preferred}=    Preferred Library
    Set Library Search Order    ${preferred}    Alpha
    ${value}=    Library Shared
    Should Be Equal    ${value}    beta

Runtime Resource Order From Library Return
    ${preferred}=    Preferred Resource
    Set Library Search Order    ${preferred}    first
    ${value}=    Resource Shared
    Should Be Equal    ${value}    second

Search Order In Conditional
    IF    ${True}
        Set Library Search Order    Beta    Alpha
    END
    ${value}=    Library Shared
    Should Be Equal    ${value}    beta

Search Order Through User Keyword
    Select Beta
    ${value}=    Library Shared
    Should Be Equal    ${value}    beta

Search Order Through Dynamic Wrapper
    Run Keyword    Set Library Search Order    Beta    Alpha
    ${value}=    Library Shared
    Should Be Equal    ${value}    beta

Explicitly Qualified Library Control
    ${value}=    Beta.Library Shared
    Should Be Equal    ${value}    beta

Caught Ambiguous Library Keyword
    Run Keyword And Expect Error    Multiple keywords with name*    Library Shared

Caught Ambiguous Resource Keyword
    Run Keyword And Expect Error    Multiple keywords with name*    Resource Shared

*** Keywords ***
Select Beta
    Set Library Search Order    Beta    Alpha
