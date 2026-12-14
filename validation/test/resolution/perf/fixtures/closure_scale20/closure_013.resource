*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         common.resource

*** Keywords ***
Closure Entry 013
    [Arguments]    ${value}
    Closure Step 013 00    ${value}
    Closure Step 013 01    ${value}
    Closure Step 013 02    ${value}
    Closure Step 013 03    ${value}
    Closure Step 013 04    ${value}
    Closure Step 013 05    ${value}
    Closure Step 013 06    ${value}
    Closure Step 013 07    ${value}
    Closure Step 013 08    ${value}
    Closure Step 013 09    ${value}

Closure Step 013 00
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 013 01
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 013 02
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 013 03
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 013 04
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 013 05
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 013 06
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 013 07
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 013 08
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 013 09
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

