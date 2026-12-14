*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         common.resource

*** Keywords ***
Closure Entry 019
    [Arguments]    ${value}
    Closure Step 019 00    ${value}
    Closure Step 019 01    ${value}
    Closure Step 019 02    ${value}
    Closure Step 019 03    ${value}
    Closure Step 019 04    ${value}
    Closure Step 019 05    ${value}
    Closure Step 019 06    ${value}
    Closure Step 019 07    ${value}
    Closure Step 019 08    ${value}
    Closure Step 019 09    ${value}

Closure Step 019 00
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 019 01
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 019 02
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 019 03
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 019 04
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 019 05
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 019 06
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 019 07
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 019 08
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 019 09
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))

