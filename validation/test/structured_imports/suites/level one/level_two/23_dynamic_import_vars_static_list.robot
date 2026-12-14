*** Settings ***
Variables    ../../../data files/config.py
*** Variables ***

*** Test Cases ***
23_dynamic_import_vars_static_list
    Import Resource    ../${FILES}[0]
    Shared Action
